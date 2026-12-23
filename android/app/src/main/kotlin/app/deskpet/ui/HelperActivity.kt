package app.deskpet.ui

import android.app.Activity
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Bundle
import android.widget.FrameLayout
import androidx.annotation.StringRes
import app.deskpet.brain
import app.deskpet.pet.PetService

/**
 * An invisible page. Android lets an app use the microphone, camera and location only
 * while one of its pages is in front. A tap anywhere closes it.
 */
abstract class HelperActivity(
    private val permission: String, @param:StringRes private val refusal: Int, private vararg val alongWith: String,
) : Activity() {
    protected lateinit var page: FrameLayout
        private set
    private var asked = false

    /** The page is in front and has its permission. */
    protected abstract fun begin()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        asked = state?.getBoolean(ASKED) ?: false
        page = FrameLayout(this).apply { setOnClickListener { finish() } }
        setContentView(page)
    }

    override fun onPause() {
        isInFront = false
        super.onPause()
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putBoolean(ASKED, asked)
    }

    override fun onResume() {
        super.onResume()
        isInFront = true
        when {
            checkSelfPermission(permission) == PERMISSION_GRANTED -> {
                PetService.sync(this)
                begin()
            }
            !asked -> {
                asked = true
                requestPermissions(arrayOf(permission, *alongWith), 0)
            }
            else -> fail(refusal)
        }
    }

    protected open fun fail(@StringRes reason: Int) {
        brain.say(getString(reason))
        finish()
    }

    companion object {
        private const val ASKED = "asked"

        /** Whether such a page now covers the app that the user sees. */
        @Volatile
        var isInFront = false
            private set
    }
}
