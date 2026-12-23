package app.deskpet.ui

import android.Manifest.permission.RECORD_AUDIO
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.core.Animal
import app.deskpet.core.Status
import app.deskpet.pet.PetService
import app.deskpet.voice.PetVoice
import app.deskpet.voice.VoiceStyle
import kotlin.math.roundToInt

/** Switches the pet on, and shows its day, the reminders and the settings. */
class MainActivity : Activity() {
    private val settings by lazy { brain.settings }
    private val permissions by lazy { permissions() }
    private val refresh = { showStatus(brain.status()) }

    // Parts that change while the page is open.
    private val showPet by lazy {
        toggle(R.string.show_pet, settings.enabled) {
            if (it != settings.enabled) {
                settings.enabled = it
                if (it) settings.listening = true
            }
            needMicrophone(it)
        }
    }
    private val listening by lazy { toggle(R.string.listen_always, settings.listening, ::setListening) }
    private val inbox by lazy { InboxCard(this, settings) }
    private val notes by lazy { NotesCard(this, brain) }
    private val wake by lazy { toggle(R.string.wake_by_name, settings.wakeByName, ::setWake) }
    private val portrait by lazy { PetPortrait(this, brain.character, PetPortrait.SITTING) }
    private val names by lazy { NamesForm(this, brain) }
    private val lessons by lazy { LessonsForm(this, brain) }
    private val hands by lazy { HandsCard(this) }
    private val setup by lazy { card(R.string.setup) {} }
    private val mood by lazy { text("") }
    private val today by lazy { DayView(this) }
    private val usual by lazy { DayView(this) }
    private val counts by lazy { text("", 13f, R.color.muted) }
    private val reminders by lazy { column {} }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        showPage(
            column {
                addView(header())
                addView(setup)
                addView(card(R.string.your_pet) {
                    addView(AnimalPicker(context, settings.animal, ::choose))
                    addView(text(getString(R.string.tricks_help), 13f, R.color.muted))
                })
                addView(card(R.string.reminders) {
                    addView(ReminderForm(context, brain) {})
                    addView(reminders)
                })
                addView(dayCard())
                addView(card(R.string.weather) { addView(TownForm(context, brain)) })
                addView(voiceCard())
                addView(card(R.string.mind) { addView(MindForm(context, brain)) })
                addView(hands.view)
                addView(inbox.view)
                addView(notes.view)
                addView(settingsCard())
            },
        )
    }

    override fun onResume() {
        super.onResume()
        brain.addListener(refresh)
        showSetup()
        hands.refresh()
        inbox.refresh()
        notes.refresh()
        refresh()
        PetService.sync(this)
    }

    override fun onPause() {
        brain.removeListener(refresh)
        super.onPause()
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, names, results)
        if (code == MICROPHONE) {
            // Switching back also stops listening.
            if (results.firstOrNull() != PERMISSION_GRANTED) wake.isChecked = false
            PetService.sync(this)
        }
        showSetup()
        hands.refresh()
        inbox.refresh()
        notes.refresh()
    }

    private fun header() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(portrait, LinearLayout.LayoutParams(dp(110), dp(92)))
        addView(column {
            addView(text(getString(R.string.app_name), 24f, bold = true))
            addView(showPet)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(14) })
    }

    private fun dayCard() = card(R.string.day) {
        addView(mood)
        addView(text(getString(R.string.today), 13f, R.color.muted).apply { setPadding(0, dp(10), 0, 0) })
        addView(today)
        addView(text(getString(R.string.usual_day), 13f, R.color.muted).apply { setPadding(0, dp(6), 0, 0) })
        addView(usual)
        addView(legend())
        addView(counts)
    }

    private fun legend() = LinearLayout(this).apply {
        setPadding(0, dp(6), 0, dp(6))
        for ((name, color) in LEGEND) {
            addView(text("■ ", 13f, color))
            addView(text(getString(name), 13f).apply { setPadding(0, 0, dp(12), 0) })
        }
    }

    private fun voiceCard() = card(R.string.talking) {
        val style = link(getString(settings.voice.label)) {}
        style.setOnClickListener { chooseVoice(style) }
        val language = link(getString(settings.language.label)) {}
        language.setOnClickListener {
            settings.language = settings.language.next()
            language.setText(settings.language.label)
        }
        addView(row(getString(R.string.voice), style))
        addView(row(getString(R.string.voice_get), link(getString(R.string.download)) { getVoices() }))
        addView(row(getString(R.string.i_speak), language))
        addView(row(getString(R.string.voice_test_row), link(getString(R.string.open)) {
            startActivity(Intent(context, VoiceTestActivity::class.java))
        }))
        addView(lessons)
        addView(listening)
        addView(text(getString(R.string.listen_always_help), 13f, R.color.muted))
        addView(wake)
        addView(names)
    }

    /** Each voice says something when it is tapped. */
    private fun chooseVoice(link: TextView) {
        val names = VoiceStyle.entries.map { getString(it.label) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.voice)
            .setSingleChoiceItems(names, settings.voice.ordinal) { _, which ->
                val chosen = VoiceStyle.entries[which]
                settings.voice = chosen
                link.setText(chosen.label)
                brain.tryVoice(chosen) {
                    if (chosen != VoiceStyle.SILENT && brain.isVoiceMissing) Toast.makeText(this, R.string.voice_missing, Toast.LENGTH_LONG).show()
                }
            }
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    /** The page of Google's speech where its voices are downloaded, or the shop if it is not installed. */
    private fun getVoices() {
        val pages = listOf(
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(PetVoice.GOOGLE),
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${PetVoice.GOOGLE}")),
        )
        for (page in pages) try {
            return startActivity(page)
        } catch (e: ActivityNotFoundException) {
            Log.w("Deskpet", "Not on this phone: $page", e)
        }
    }

    private fun choose(animal: Animal) {
        settings.animal = animal
        portrait.character = brain.character
        names.reload()
        brain.say(getString(R.string.new_pet, getString(animal.label)))
    }

    private fun setListening(on: Boolean) {
        if (on == settings.listening) return
        if (on) settings.listening = true else brain.stopListening()
        needMicrophone(on)
    }

    private fun setWake(on: Boolean) {
        settings.wakeByName = on
        needMicrophone(on)
    }

    private fun needMicrophone(on: Boolean) {
        if (on && checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED) {
            requestPermissions(arrayOf(RECORD_AUDIO), MICROPHONE)
        } else {
            PetService.sync(this)
        }
    }

    private fun settingsCard() = card(R.string.settings) {
        val size = link(getString(settings.size.label)) {}
        size.setOnClickListener {
            settings.size = settings.size.next()
            size.setText(settings.size.label)
        }
        addView(row(getString(R.string.size), size))
        addView(toggle(R.string.stay_where_dropped, settings.stayWhereDropped) { settings.stayWhereDropped = it })
        addView(toggle(R.string.pause_walking, settings.paused) { settings.paused = it })
        addView(toggle(R.string.sound, settings.sound) { settings.sound = it })
        addView(toggle(R.string.animal_sounds, settings.animalSounds) { settings.animalSounds = it })
        addView(toggle(R.string.hide_in_landscape, settings.hideInLandscape) { settings.hideInLandscape = it })
        addView(toggle(R.string.watermark, settings.watermark) { settings.watermark = it })
        addView(toggle(R.string.start_on_boot, settings.startOnBoot) { settings.startOnBoot = it })
    }

    /** Lists only what is still missing, and disappears when nothing is. */
    private fun showSetup() {
        val missing = permissions.filterNot { it.isGranted() }
        setup.visibility = if (missing.isEmpty()) LinearLayout.GONE else LinearLayout.VISIBLE
        setup.removeViews(1, setup.childCount - 1)
        for (permission in missing) {
            setup.addView(row(getString(permission.reason), link(getString(R.string.allow), permission.ask)))
        }
    }

    private fun showStatus(status: Status) {
        showPet.isChecked = settings.enabled
        listening.isChecked = settings.listening
        mood.text = getString(
            R.string.mood, status.feeling, status.routine, percent(status.energy), percent(status.joy),
        )
        today.show(status.today, status.slot)
        usual.show(status.usual, status.slot)
        counts.text = getString(R.string.counts, status.pets, status.naps)
        lessons.show(status.lessons)
        notes.show(status.notes)
        reminders.removeAllViews()
        status.entries.forEachIndexed { index, words ->
            val remove = link("✕") { brain.remove(index) }
            remove.contentDescription = getString(R.string.remove, words)
            reminders.addView(row(words, remove), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun percent(value: Float) = (value * 100).roundToInt()

    private companion object {
        val LEGEND = listOf(
            R.string.sleep to R.color.day_sleep,
            R.string.rest to R.color.day_rest,
            R.string.out to R.color.day_active,
            R.string.play to R.color.day_play,
        )
    }
}
