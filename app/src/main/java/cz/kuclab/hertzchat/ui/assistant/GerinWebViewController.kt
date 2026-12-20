package cz.kuclab.hertzchat.ui.assistant

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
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
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var activePermission: GerinPermissionRequest? = null
    private var activeJsDialog: GerinJsDialogRequest? = null

    init {
        WebView.setWebContentsDebuggingEnabled(false)
    }

    @Synchronized
    fun view(): WebView {
        check(!destroyed) { "Gerin controller is destroyed" }
        webView?.let { return it }
        return createWebView().also { webView = it }
    }

    fun ensureLoaded() {
        if (destroyed || hasLoaded) return
        hasLoaded = true
        view().loadUrl(lastUrl ?: GERIN_URL)
    }

    fun reload() {
        if (destroyed) return
        error.value = null
        loading.value = true
        view().reload()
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
        webView?.destroy()
        webView = null
        hasLoaded = false
        error.value = null
        loading.value = true
        version.value += 1
        ensureLoaded()
    }

    fun clearSiteData() {
        if (destroyed) return
        cancelPendingRequests()
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            view().clearCache(true)
            view().clearHistory()
            lastUrl = GERIN_URL
            hasLoaded = false
            error.value = null
            loading.value = true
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
        activeJsDialog?.let { dialog ->
            when (dialog.kind) {
                GerinJsDialogKind.ALERT -> dialog.result?.cancel()
                GerinJsDialogKind.CONFIRM -> dialog.result?.cancel()
                GerinJsDialogKind.PROMPT -> dialog.promptResult?.cancel()
            }
        }
        activeJsDialog = null
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        cancelPendingRequests()
        CookieManager.getInstance().flush()
        webView?.destroy()
        webView = null
    }

    // These WebSettings flags are deprecated because file URLs are dangerous;
    // we intentionally set both to false as a defense-in-depth measure.
    @Suppress("DEPRECATION")
    private fun createWebView(): WebView = WebView(context.applicationContext).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.useWideViewPort = true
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
                if (!request.isForMainFrame) return
                loading.value = false
                this@GerinWebViewController.error.value = error.description?.toString() ?: "Web se nepodařilo načíst"
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (!request.isForMainFrame) return
                loading.value = false
                error.value = "HTTP ${errorResponse.statusCode}"
            }

            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                recreate()
                return true
            }
        }

        webChromeClient = object : WebChromeClient() {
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
                helper.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(popup: WebView, request: WebResourceRequest): Boolean {
                        when (gerinNavigationPolicy(request.url.scheme, request.url.host)) {
                            GerinNavigation.STAY -> view.loadUrl(request.url.toString())
                            GerinNavigation.EXTERNAL -> openExternal(request.url)
                            GerinNavigation.BLOCK -> Unit
                        }
                        popup.destroy()
                        return true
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
            }.onFailure { notices.tryEmit("Stažení se nepodařilo spustit") }
        }
    }

    /** False means WebView should load the URL itself. */
    private fun navigate(uri: Uri): Boolean {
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
        }.onFailure { notices.tryEmit("Odkaz se nepodařilo otevřít") }
    }
}
