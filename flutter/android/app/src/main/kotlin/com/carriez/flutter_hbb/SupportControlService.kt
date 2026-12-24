package com.carriez.flutter_hbb

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import ffi.FFI
import org.json.JSONObject
import java.security.MessageDigest

/**
 * NextPOS: the support app's private service, for the NextPOS apps only (NXTPOSV2-358).
 *
 * Bound with a Messenger. Every call is checked: the caller's package (from the system, not
 * from the caller) must be in the built-in list and signed with a listed certificate. Nothing
 * here ever returns the access secret.
 *
 * Calls: [MSG_STATUS] (any listed app) answers with the RustDesk ID, whether screen sharing is
 * ready, how many sessions are signed in, and whether the app in charge is the caller.
 */
class SupportControlService : Service() {
    companion object {
        private const val TAG = "NextposControl"
        const val MSG_STATUS = 1

        const val RESULT_OK = 0
        const val RESULT_REFUSED = 1
        const val RESULT_UNKNOWN_CALL = 2

        private val ALLOWED: Map<String, Set<String>> by lazy {
            NextposCallers.parse(BuildConfig.NEXTPOS_CALLERS)
        }
    }

    private lateinit var messenger: Messenger

    override fun onCreate() {
        super.onCreate()
        messenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
            handle(msg)
            true
        })
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    /** The caller's package, from the uid the system stamped on the message. Shared uids are refused. */
    private fun callerPackage(msg: Message): String? {
        val uid = msg.sendingUid
        if (uid < 0) return null
        return packageManager.getPackagesForUid(uid)?.singleOrNull()
    }

    /** SHA-256 of each certificate `pkg` is signed with now; empty when it can't be read. */
    private fun certsOf(pkg: String): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return emptyList()
        return try {
            val info = packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            val signers = info.signingInfo?.apkContentsSigners ?: return emptyList()
            val sha = MessageDigest.getInstance("SHA-256")
            signers.map { s -> sha.digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }
        } catch (e: PackageManager.NameNotFoundException) {
            emptyList()
        }
    }

    private fun verifiedInstalled(): Set<String> =
        ALLOWED.keys.filter { NextposCallers.isAllowed(ALLOWED, it, certsOf(it)) }.toSet()

    private fun handle(msg: Message) {
        val pkg = callerPackage(msg)
        val reply = Message.obtain(null, msg.what)
        if (!NextposCallers.isAllowed(ALLOWED, pkg, if (pkg == null) emptyList() else certsOf(pkg))) {
            Log.w(TAG, "refused call ${msg.what} from ${pkg ?: "an unknown caller"}")
            reply.arg1 = RESULT_REFUSED
        } else {
            when (msg.what) {
                MSG_STATUS -> {
                    reply.arg1 = RESULT_OK
                    reply.data = status(pkg!!)
                }
                else -> reply.arg1 = RESULT_UNKNOWN_CALL
            }
        }
        try {
            msg.replyTo?.send(reply)
        } catch (e: Exception) {
            Log.w(TAG, "couldn't answer ${pkg ?: "the caller"}: $e")
        }
    }

    private fun status(caller: String): Bundle {
        val native = try {
            JSONObject(FFI.nextposStatus())
        } catch (e: Exception) {
            JSONObject()
        }
        return Bundle().apply {
            putString("rustdesk_id", native.optString("rustdesk_id", ""))
            putInt("sessions", native.optInt("sessions", 0))
            putBoolean("secret_set", native.optBoolean("secret_set", false))
            putBoolean("screen_ready", MainService.isReady)
            putBoolean("in_charge", NextposCallers.inCharge(verifiedInstalled()) == caller)
        }
    }
}
