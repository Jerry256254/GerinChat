package cz.kuclab.hertzchat.ui.assistant

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.URLUtil
import cz.kuclab.hertzchat.BuildConfig
import cz.kuclab.hertzchat.R
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

enum class GerinJsDialogKind { ALERT, CONFIRM, PROMPT }

data class GerinPermissionRequest(
    val request: PermissionRequest,
    val resources: Array<String>,
    val permissions: Array<String>,
    val origin: String,
)

data class GerinJsDialogRequest(
    val kind: GerinJsDialogKind,
    val message: String,
    val defaultValue: String = "",
    val result: JsResult? = null,
    val promptResult: JsPromptResult? = null,
)

/** Process-local owner of the warm Gerin WebView. Create on the main thread; destroy with the host. */
class GerinWebViewController(private val context: Context) {
    val loading = MutableStateFlow(true)
    val progress = MutableStateFlow(0f)
    val error = MutableStateFlow<String?>(null)
    val version = MutableStateFlow(0L)
    val notices = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val fileChooserRequests = MutableSharedFlow<Intent>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val permissionRequests = MutableSharedFlow<GerinPermissionRequest>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val jsDialogRequests = MutableSharedFlow<GerinJsDialogRequest>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @Volatile private var webView: WebView? = null
    @Volatile private var lastUrl: String? = null
    @Volatile private var hasLoaded = false
    @Volatile private var destroyed = false
    /** Bumped by destroy()/recreate()/clearSiteData() to invalidate stale async callbacks. Main-thread confined. */
    @Volatile private var generation = 0L
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var activePermission: GerinPermissionRequest? = null
    private var activeJsDialog: GerinJsDialogRequest? = null

    init {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    }

    @Synchronized
    fun view(): WebView {
        check(!destroyed) { "Gerin controller is destroyed" }
        webView?.let { return it }
        return createWebView().also { webView = it }
    }

    fun ensureLoaded() {
        if (destroyed || hasLoaded) return
        generation += 1
        hasLoaded = true
        view().loadUrl(lastUrl ?: GERIN_URL)
    }

    /** Opens a verified Gerin web section in the existing origin-scoped session. */
    fun open(url: String) {
        if (destroyed) return
        val uri = Uri.parse(url)
        val allowedSection = isGerinWebSectionPath(uri.encodedPath)
        if (!isTrustedGerinOrigin(uri.scheme, uri.host) || !allowedSection ||
            uri.encodedQuery != null || uri.encodedFragment != null
        ) {
            // In particular, never load OAuth authorize/callback URLs or tokens here.
            return
        }
        lastUrl = url
        hasLoaded = true
        generation += 1
        error.value = null
        loading.value = true
        view().loadUrl(url)
    }

    fun reload() {
        if (destroyed) return
        generation += 1
        error.value = null
        loading.value = true
        if (hasLoaded) view().reload() else ensureLoaded()
    }

    fun pause() {
        if (destroyed) return
        webView?.onPause()
        webView?.pauseTimers()
        CookieManager.getInstance().flush()
    }

    fun resume() {
        if (destroyed) return
        webView?.onResume()
        webView?.resumeTimers()
    }

    fun recreate() {
        if (destroyed) return
        // Invalidate pending async callbacks (e.g. clearSiteData) from the old generation.
        generation += 1
        val old = webView
        webView = null
        hasLoaded = false
        error.value = null
        loading.value = true
        // AndroidView must not keep a destroyed renderer attached. The screen
        // keys both the view and ensureLoaded by version, then creates a fresh one.
        old?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
        version.value += 1
    }

    /** Invalidates async work when the host leaves or starts a newer navigation. */
    fun invalidatePendingCallbacks() {
        generation += 1
    }

    fun clearSiteData() {
        if (destroyed) return
        cancelPendingRequests()
        // A newer clearSiteData() invalidates any older pending callback.
        val token = ++generation
        CookieManager.getInstance().removeAllCookies {
            // Async callback: it may run after destroy()/recreate() or a newer
            // clearSiteData(). Bail out before touching WebStorage/WebView, where
            // view() would throw on a destroyed controller or hit a newer WebView.
            if (destroyed || generation != token) return@removeAllCookies
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            view().clearCache(true)
            view().clearHistory()
            lastUrl = GERIN_URL
            hasLoaded = false
            error.value = null
            loading.value = true
            // Recheck before reloading so a stale callback cannot trigger an
            // unwanted hidden reload on a newer generation.
            if (destroyed || generation != token) return@removeAllCookies
            // Reload only after the async cookie wipe, never with the old session.
            ensureLoaded()
        }
    }

    fun completeFileChooser(resultCode: Int, data: Intent?) {
        val callback = pendingFileCallback ?: return
        pendingFileCallback = null
        callback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
    }

    fun respondPermission(pending: GerinPermissionRequest, grant: Boolean) {
        if (activePermission !== pending) return
        activePermission = null
        if (grant) pending.request.grant(pending.resources) else pending.request.deny()
    }

    fun respondJsDialog(pending: GerinJsDialogRequest, accepted: Boolean, text: String? = null) {
        if (activeJsDialog !== pending) return
        activeJsDialog = null
        when (pending.kind) {
            GerinJsDialogKind.ALERT -> pending.result?.confirm()
            GerinJsDialogKind.CONFIRM -> if (accepted) pending.result?.confirm() else pending.result?.cancel()
            GerinJsDialogKind.PROMPT -> if (accepted) pending.promptResult?.confirm(text.orEmpty()) else pending.promptResult?.cancel()
        }
    }

    fun cancelPendingRequests() {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        activePermission?.request?.deny()
        activePermission = null
        activeJsDialog?.let(::cancelJsDialog)
        activeJsDialog = null
    }

    private fun cancelJsDialog(dialog: GerinJsDialogRequest) {
        when (dialog.kind) {
            GerinJsDialogKind.ALERT, GerinJsDialogKind.CONFIRM -> dialog.result?.cancel()
            GerinJsDialogKind.PROMPT -> dialog.promptResult?.cancel()
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        // Invalidate pending async callbacks (e.g. clearSiteData).
        generation += 1
        cancelPendingRequests()
        CookieManager.getInstance().flush()
        webView?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
        webView = null
    }

    // These WebSettings flags are deprecated because file URLs are dangerous;
    // we intentionally set both to false as a defense-in-depth measure.
    @Suppress("DEPRECATION")
    private fun createWebView(): WebView = WebView(context.applicationContext).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
        // Honor the site's mobile viewport and scale any wider content to the
        // visible WebView instead of clipping it beneath the app chrome.
        settings.loadWithOverviewMode = true
        settings.setSupportMultipleWindows(true)
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.mediaPlaybackRequiresUserGesture = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.allowFileAccessFromFileURLs = false
        settings.allowUniversalAccessFromFileURLs = false
        settings.setGeolocationEnabled(false)
        settings.safeBrowsingEnabled = true
        settings.cacheMode = WebSettings.LOAD_DEFAULT

        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(this, false)

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                navigate(request.url)

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                lastUrl = url
                loading.value = true
                error.value = null
                cookies.setAcceptThirdPartyCookies(view, isGoogleAuthHost(Uri.parse(url).host))
            }

            override fun onPageFinished(view: WebView, url: String) {
                lastUrl = url
                loading.value = false
                this@GerinWebViewController.progress.value = 1f
                cookies.flush()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (BuildConfig.DEBUG) {
                    Log.w("GerinWebView", "Resource failed on ${request.url.host}: ${error.errorCode}")
                }
                if (!request.isForMainFrame) return
                loading.value = false
                this@GerinWebViewController.error.value = error.description?.toString()
                    ?: context.getString(R.string.gerin_web_load_failed)
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (!request.isForMainFrame) return
                loading.value = false
                error.value = context.getString(R.string.gerin_http_error, errorResponse.statusCode)
            }

            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                recreate()
                return true
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                if (BuildConfig.DEBUG) {
                    Log.d("GerinWebView", "JS ${message.lineNumber()}: ${message.message().take(500)}")
                }
                return false
            }

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                this@GerinWebViewController.progress.value = newProgress / 100f
            }

            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                val uri = Uri.parse(view.url.orEmpty())
                if (!isTrustedGerinOrigin(uri.scheme, uri.host, allowGoogleAuth = true)) {
                    callback.onReceiveValue(null)
                    return true
                }
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = callback
                val mimeTypes = gerinMimeTypes(params.acceptTypes)
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    if (mimeTypes.isNotEmpty()) putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
                }
                fileChooserRequests.tryEmit(intent)
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val originUri = request.origin
                val origin = originUri?.host.orEmpty()
                if (!isTrustedGerinOrigin(originUri?.scheme, origin)) {
                    request.deny()
                    return
                }
                val mapping = mapOf(
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE to android.Manifest.permission.RECORD_AUDIO,
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE to android.Manifest.permission.CAMERA,
                )
                val resources = request.resources.filter { it in mapping }.toTypedArray()
                if (resources.size != request.resources.size || resources.isEmpty()) {
                    request.deny()
                    return
                }
                val pending = GerinPermissionRequest(
                    request = request,
                    resources = resources,
                    permissions = resources.map { mapping.getValue(it) }.toTypedArray(),
                    origin = origin,
                )
                activePermission?.request?.deny()
                activePermission = pending
                permissionRequests.tryEmit(pending)
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: android.webkit.GeolocationPermissions.Callback) {
                callback.invoke(origin, false, false)
            }

            // Same intentional file-URL lockdown as createWebView().
            @Suppress("DEPRECATION")
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                val helper = WebView(view.context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.allowFileAccessFromFileURLs = false
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.safeBrowsingEnabled = true
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                }
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: run {
                    helper.destroy()
                    return false
                }
                fun routePopup(popup: WebView, uri: Uri): Boolean {
                    // window.open()/target=_blank first creates an unattached helper.
                    // Route its initial page as well as later redirects back to the
                    // visible WebView (or the external browser), then destroy it.
                    if (uri.scheme.equals("about", ignoreCase = true)) return false
                    view.post {
                        if (destroyed) return@post
                        when (gerinNavigationPolicy(uri.scheme, uri.host)) {
                            GerinNavigation.STAY -> view.loadUrl(uri.toString())
                            GerinNavigation.EXTERNAL -> openExternal(uri)
                            GerinNavigation.BLOCK -> Unit
                        }
                    }
                    popup.stopLoading()
                    (popup.parent as? ViewGroup)?.removeView(popup)
                    popup.destroy()
                    return true
                }
                helper.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(popup: WebView, request: WebResourceRequest): Boolean =
                        routePopup(popup, request.url)

                    override fun onPageStarted(popup: WebView, url: String, favicon: android.graphics.Bitmap?) {
                        if (url.isEmpty() || url.equals("about:blank", ignoreCase = true)) return
                        routePopup(popup, Uri.parse(url))
                    }
                }
                transport.webView = helper
                resultMsg.sendToTarget()
                return true
            }

            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                if (!isTrustedGerinOrigin(Uri.parse(url).scheme, Uri.parse(url).host)) {
                    result.cancel()
                    return true
                }
                val pending = GerinJsDialogRequest(GerinJsDialogKind.ALERT, message, result = result)
                activeJsDialog?.let(::cancelJsDialog)
                activeJsDialog = pending
                jsDialogRequests.tryEmit(pending)
                return true
            }

            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
                if (!isTrustedGerinOrigin(Uri.parse(url).scheme, Uri.parse(url).host)) {
                    result.cancel()
                    return true
                }
                val pending = GerinJsDialogRequest(GerinJsDialogKind.CONFIRM, message, result = result)
                activeJsDialog?.let(::cancelJsDialog)
                activeJsDialog = pending
                jsDialogRequests.tryEmit(pending)
                return true
            }

            override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String, result: JsPromptResult): Boolean {
                if (!isTrustedGerinOrigin(Uri.parse(url).scheme, Uri.parse(url).host)) {
                    result.cancel()
                    return true
                }
                val pending = GerinJsDialogRequest(GerinJsDialogKind.PROMPT, message, defaultValue, promptResult = result)
                activeJsDialog?.let(::cancelJsDialog)
                activeJsDialog = pending
                jsDialogRequests.tryEmit(pending)
                return true
            }
        }

        setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val uri = Uri.parse(url)
            if (gerinNavigationPolicy(uri.scheme, uri.host) != GerinNavigation.STAY) return@setDownloadListener
            runCatching {
                val filename = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val request = DownloadManager.Request(uri)
                    .setMimeType(mimeType)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, filename)
                request.addRequestHeader("User-Agent", userAgent)
                CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
                context.getSystemService(DownloadManager::class.java).enqueue(request)
            }.onFailure { notices.tryEmit(context.getString(R.string.gerin_download_failed)) }
        }
    }

    /** False means WebView should load the URL itself. */
    private fun navigate(uri: Uri): Boolean {
        generation += 1
        return when (gerinNavigationPolicy(uri.scheme, uri.host)) {
            GerinNavigation.STAY -> false
            GerinNavigation.EXTERNAL -> {
                openExternal(uri)
                true
            }
            GerinNavigation.BLOCK -> true
        }
    }

    private fun openExternal(uri: Uri) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { notices.tryEmit(context.getString(R.string.gerin_link_open_failed)) }
    }
}
