package com.carriez.flutter_hbb

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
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
 * is refused and nothing happens. It has no screen of its own. It answers once staff have
 * chosen: done (RESULT_OK), staff said no, refused, or switched off (contract section 8).
 */
class TurnOnSupportActivity : Activity() {
    companion object {
        private const val TAG = "NextposTurnOn"
        const val ACTION_TURN_ON = "ca.nextpos.support.action.TURN_ON"
        const val RESULT_REFUSED = 2
        /** The store has support switched off; only the app in charge's switch-on call changes that. */
        const val RESULT_SWITCHED_OFF = 3
        /** Staff tapped Cancel (or went back) on Android's screen-sharing prompt. */
        const val RESULT_STAFF_SAID_NO = 4
        private const val ASKING = "nextpos-asking"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recreated while the prompt is open (a turn of the screen): the answer still comes
        // to onActivityResult, so ask nothing again.
        if (savedInstanceState?.getBoolean(ASKING) == true) { asking = true; return }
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
        // Ask here rather than through PermissionRequestTransparentActivity, so the answer
        // comes back to us and on to NextPOS.
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val ask = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
        asking = true
        startActivityForResult(ask, REQ_REQUEST_MEDIA_PROJECTION)
    }

    private var asking = false

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(ASKING, asking)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_REQUEST_MEDIA_PROJECTION) return
        asking = false
        if (resultCode == RESULT_OK && data != null) {
            Log.i(TAG, "staff allowed screen sharing")
            val start = Intent(this, MainService::class.java).apply {
                action = ACT_INIT_MEDIA_PROJECTION_AND_SERVICE
                putExtra(EXT_MEDIA_PROJECTION_RES_INTENT, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(start) else startService(start)
            setResult(RESULT_OK)
        } else {
            Log.i(TAG, "staff said no to screen sharing")
            setResult(RESULT_STAFF_SAID_NO)
        }
        finish()
    }
}
