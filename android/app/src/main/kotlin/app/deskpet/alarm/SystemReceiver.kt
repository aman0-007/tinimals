package app.deskpet.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.deskpet.brain
import app.deskpet.pet.PetService

/** Restores alarms and the pet after a restart, an update or a clock change. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val brain = context.brain
        brain.wake()
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> if (brain.settings.startOnBoot) PetService.sync(context)
            Intent.ACTION_MY_PACKAGE_REPLACED -> PetService.sync(context)
        }
    }
}
