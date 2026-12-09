package com.example.audiorouter

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.widget.*
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private var router: IRouter? = null
    private lateinit var out: TextView
    private lateinit var chosenLabel: TextView
    private var chosenPkg: String? = null

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) {
            router = IRouter.Stub.asInterface(b); say("Router service connected")
        }
        override fun onServiceDisconnected(n: ComponentName) { router = null; say("Router service disconnected") }
    }

    private val permListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) bind() else say("Shizuku permission denied")
    }

    private fun say(s: String) = runOnUiThread { out.text = "$s\n\n${out.text}" }

    private fun bind() {
        val args = Shizuku.UserServiceArgs(ComponentName(packageName, RouterService::class.java.name))
            .daemon(false).processNameSuffix("router").debuggable(true).version(1)
        Shizuku.bindUserService(args, conn)
    }

    private fun connect() {
        if (!Shizuku.pingBinder()) { say("Shizuku is not running. Start it first."); return }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) Shizuku.requestPermission(1)
        else bind()
    }

    private fun pickApp() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Choose app")
            .setItems(apps.map { it.first }.toTypedArray()) { _, i ->
                chosenPkg = apps[i].second
                chosenLabel.text = "App: ${apps[i].first}"
            }.show()
    }

    private fun go(type: Int) {
        val r = router ?: run { say("Tap 1. Connect first"); return }
        val p = chosenPkg ?: run { say("Choose an app first"); return }
        val uid = try { packageManager.getApplicationInfo(p, 0).uid }
        catch (e: Exception) { say("App not found: $p"); return }
        Thread { say(r.route(uid, type)) }.start()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Shizuku.addRequestPermissionResultListener(permListener)
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 80, 40, 40) }
        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }
        out = TextView(this).apply { text = "Ready." }
        chosenLabel = TextView(this).apply { text = "App: none chosen"; textSize = 16f }
        l.addView(btn("1. Connect (Shizuku)") { connect() })
        l.addView(btn("2. Choose app") { pickApp() })
        l.addView(chosenLabel)
        l.addView(btn("3. Send app to PHONE SPEAKER") { go(2) })
        l.addView(btn("3. Send app to BLUETOOTH") { go(8) })
        l.addView(btn("4. Stop routing") { Thread { say(router?.stop() ?: "Not connected") }.start() })
        l.addView(ScrollView(this).apply { addView(out) })
        setContentView(l)
    }

    override fun onDestroy() { Shizuku.removeRequestPermissionResultListener(permListener); super.onDestroy() }
}
