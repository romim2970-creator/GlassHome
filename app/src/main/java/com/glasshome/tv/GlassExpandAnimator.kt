package com.glasshome.tv

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.graphics.Rect
import android.view.View
import android.view.animation.DecelerateInterpolator

object GlassExpandAnimator {
    fun expandAndRun(overlay: View, sourceView: View?, liteMode: Boolean, onLaunch: () -> Unit) {
        if (liteMode || sourceView == null) {
            onLaunch()
            return
        }

        val root = overlay.parent as? View ?: run {
            onLaunch()
            return
        }

        val srcRect = Rect()
        val rootRect = Rect()
        sourceView.getGlobalVisibleRect(srcRect)
        root.getGlobalVisibleRect(rootRect)

        val scaleX = (srcRect.width().toFloat() / root.width.coerceAtLeast(1)).coerceIn(0.08f, 1f)
        val scaleY = (srcRect.height().toFloat() / root.height.coerceAtLeast(1)).coerceIn(0.08f, 1f)
        val cx = (srcRect.exactCenterX() - rootRect.left) - (root.width / 2f)
        val cy = (srcRect.exactCenterY() - rootRect.top) - (root.height / 2f)

        overlay.animate().cancel()
        overlay.visibility = View.VISIBLE
        overlay.alpha = 0.25f
        overlay.scaleX = scaleX
        overlay.scaleY = scaleY
        overlay.translationX = cx
        overlay.translationY = cy

        overlay.animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationX(0f)
            .translationY(0f)
            .alpha(0.92f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onLaunch()
                    overlay.postDelayed({
                        overlay.animate().alpha(0f).setDuration(160L).withEndAction {
                            overlay.visibility = View.GONE
                        }.start()
                    }, 180L)
                }
            })
            .start()
    }
}
