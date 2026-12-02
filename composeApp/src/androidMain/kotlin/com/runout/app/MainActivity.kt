package com.runout.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.runout.app.camera.androidIncomingPhotoReader
import com.runout.app.navigation.IncomingPhotoInbox

/**
 * The only screen of the app. It is a `singleTask` activity (see the manifest): a photo shared to Runout while it is
 * already open reaches this instance through [onNewIntent] instead of starting a second copy of the app inside the
 * sharing app's task.
 */
class MainActivity : ComponentActivity() {
    /** Where a shared photo waits until the app can deal with it. */
    internal val incomingPhotos: IncomingPhotoInbox by lazy { IncomingPhotoInbox(androidIncomingPhotoReader(this)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A restored activity is handed the intent it was first started with; that share was dealt with already.
        if (savedInstanceState == null) offerIncomingPhoto(intent)
        setContent {
            App(incomingPhotos = incomingPhotos)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        offerIncomingPhoto(intent)
    }

    private fun offerIncomingPhoto(intent: Intent?) {
        // Started again from the recent apps list, the system hands over the old share once more: not a new one.
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        incomingPhotoFromIntent(intent, packageName, packageManager)?.let(incomingPhotos::offer)
    }
}
