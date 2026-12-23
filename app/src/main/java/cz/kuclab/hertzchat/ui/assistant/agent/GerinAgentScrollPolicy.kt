package cz.kuclab.hertzchat.ui.assistant.agent

/** Reverse-layout index 0/1 means the newest row is still on screen. */
internal fun agentShouldFollowLatest(firstVisibleItemIndex: Int): Boolean =
    firstVisibleItemIndex <= 1

/** Same threshold as the existing P2P chat screens' shared scroll-down button. */
internal fun agentScrollDownVisible(firstVisibleItemIndex: Int): Boolean =
    firstVisibleItemIndex > 2
