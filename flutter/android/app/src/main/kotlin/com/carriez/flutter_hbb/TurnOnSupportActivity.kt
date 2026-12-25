package com.carriez.flutter_hbb

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log

/**
 * NextPOS: "Turn on remote support" (owner, 2026-12-24; NXTPOSV2-358).
 *
 * After a restart, screen sharing needs one tap from staff. NextPOS's button opens this with
 * an explicit intent (action [ACTION_TURN_ON]); it checks the app that opened it is a listed
 * NextPOS app signed with its listed certificate, then shows Android's screen-sharing prompt.
 * Staff tap Allow and support is ready. Only the app in charge may open it; anything else
 * is refused and nothing happens. It has no screen of its own.
 */
class TurnOnSupportActivity : Activity() {
    companion object {
        private const val TAG = "NextposTurnOn"
        const val ACTION_TURN_ON = "ca.nextpos.support.action.TURN_ON"
        const val RESULT_REFUSED = 2
        /** The store has support switched off; only the app in charge's switch-on call changes that. */
        const val RESULT_SWITCHED_OFF = 3
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Who opened it, as the system tells it: the opener's uid when it shares its identity
        // (Android 14+, ActivityOptions.setShareIdentityEnabled(true)), otherwise the calling
        // package when opened with startActivityForResult. Neither can be set by the opener.
        val uid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) launchedFromUid else -1
        val opener = NextposCallers.packageOf(packageManager, uid) ?: callingPackage
        // Only the app in charge switches support on (contract section 8, v0.117).
        val allowed = NextposCallers.mayTurnOn(NextposCallers.builtIn, opener) { NextposCallers.certsOf(packageManager, it) }
        if (intent?.action != ACTION_TURN_ON || !allowed) {
            Log.w(TAG, "refused: opened by ${opener ?: "an unknown app"}")
            setResult(RESULT_REFUSED)
            finish()
            return
        }
        if (NextposSwitch.isOff(this)) {
            Log.w(TAG, "not turned on: the store has support switched off")
            setResult(RESULT_SWITCHED_OFF)
            finish()
            return
        }
        Log.i(TAG, "turn on, asked by $opener")
        if (MainService.isReady) {
            // Screen sharing is already on: nothing to ask.
            setResult(RESULT_OK)
            finish()
            return
        }
        startActivity(Intent(this, PermissionRequestTransparentActivity::class.java).apply {
            action = ACT_REQUEST_MEDIA_PROJECTION
        })
        setResult(RESULT_OK)
        finish()
    }
}
