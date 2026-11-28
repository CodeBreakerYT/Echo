package com.example.echo

import android.app.Application
import com.example.echo.audio.Analyzer
import com.example.echo.audio.PlayerController
import com.example.echo.audio.Recorder
import com.example.echo.data.EchoDb
import com.example.echo.data.Prefs
import java.io.File

class EchoApp : Application() {
    val db by lazy { EchoDb.create(this) }
    val prefs by lazy { Prefs(this) }
    val analyzer by lazy { Analyzer() }
    val player by lazy { PlayerController(this, db.dao(), analyzer) }
    val recorder by lazy { Recorder(File(filesDir, "recordings"), analyzer) }
}
