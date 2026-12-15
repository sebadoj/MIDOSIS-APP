package uy.midosis.guardian

import android.app.Application

class App : Application() {
    override fun onCreate() { super.onCreate(); Avisos.canales(this) }
}
