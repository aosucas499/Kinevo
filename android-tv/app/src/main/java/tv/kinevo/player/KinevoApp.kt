package tv.kinevo.player

import android.app.Application
import tv.kinevo.player.engine.KinevoMpvEngine

class KinevoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        KinevoMpvEngine.installConfigIfNeeded(this)
    }
}
