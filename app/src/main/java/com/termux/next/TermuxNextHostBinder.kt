package com.termux.next

import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.termux.next.ui.TermuxNextChatOverlay
import com.termux.next.ui.TermuxNextRawTopBar

object TermuxNextHostBinder {

    @JvmStatic
    fun bindChatOverlay(composeView: ComposeView, controller: TermuxNextController) {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            TermuxNextChatOverlay(controller = controller)
        }
    }

    @JvmStatic
    fun bindRawTopBar(
        composeView: ComposeView,
        controller: TermuxNextController,
        onOpenNativeDrawer: Runnable
    ) {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent {
            TermuxNextRawTopBar(
                controller = controller,
                onOpenNativeDrawer = { onOpenNativeDrawer.run() }
            )
        }
    }
}
