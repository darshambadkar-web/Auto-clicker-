package app.autoclicker.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import app.autoclicker.data.MacroStore
import app.autoclicker.service.AutoClickerService

/** Invisible screen behind "play macro" Home screen shortcuts. */
class RunShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val macro = MacroStore.get(intent.getStringExtra(MainActivity.EXTRA_MACRO_ID))
        val service = AutoClickerService.instance.value
        when {
            macro == null -> toast("This macro was deleted")
            service == null -> {
                toast("Turn on Auto Clicker in Accessibility settings first")
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            service.isBusy -> toast("Auto Clicker is already running")
            else -> service.play(macro)
        }
        finish()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
