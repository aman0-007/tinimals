package app.deskpet.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import app.deskpet.R
import app.deskpet.alarm.AlarmScheduler
import app.deskpet.alarm.Notifications
import app.deskpet.alarm.Ringer
import app.deskpet.device.Apps
import app.deskpet.device.Flashlight
import app.deskpet.device.Forecast
import app.deskpet.device.Launcher
import app.deskpet.device.MusicKeys
import app.deskpet.device.Place
import app.deskpet.camera.Darkroom
import app.deskpet.camera.Photo
import app.deskpet.camera.SnapActivity
import app.deskpet.hands.Errands
import app.deskpet.hands.Hands
import app.deskpet.hands.HandsService
import app.deskpet.hands.Mark
import app.deskpet.hands.Phone
import app.deskpet.hands.Step
import app.deskpet.hands.Rescue
import app.deskpet.hands.Pilot
import app.deskpet.hands.Mind
import app.deskpet.hands.CannotDo
import app.deskpet.hands.TaskNames
import app.deskpet.ui.PetPortrait
import app.deskpet.mind.Advice
import app.deskpet.mind.AboutScreen
import app.deskpet.mind.Advisor
import app.deskpet.mind.NoAdvice
import app.deskpet.mind.Trouble
import app.deskpet.ui.MindForm
import app.deskpet.voice.Listener
import app.deskpet.voice.PetVoice
import app.deskpet.voice.AndroidSounds
import app.deskpet.voice.Session
import app.deskpet.voice.Silencer
import app.deskpet.voice.SpokenLanguage
import app.deskpet.voice.VoiceStyle
import app.deskpet.voice.WakeWords
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import org.json.JSONObject

/**
 * The one pet of this app. It keeps reminders going whether or not the pet is
 * on screen; the overlay and the app's screens are views onto it.
 * Main thread only.
 */
class Brain(
    private val context: Context,
    private val forecast: Forecast = Forecast(),
    private val advisor: Advisor = Advisor(
        context.assets.read("advisor.txt").decodeToString(), context.assets.read("atlas.txt").decodeToString(), context.assets.read("pilot.txt").decodeToString(),
    ),
    /** The phone to touch, or null without Android's permission. */
    private val phone: () -> Phone? = { HandsService.connected },
) {
    val settings = Settings(context)
    private var animal = settings.animal
    var character = Character(context.assets, animal.id)
        private set
    val listener = Listener(context) { settings.language }
    val picture = Picture()
    var speech: Speech? = null
        private set

    /** Set while the pet is out on the screen. Nothing is sent while the user cannot see and stop it. */
    var isVisible = false
        set(value) {
            field = value
            if (!value) errands.forget()
        }

    /** Set while the service may use the microphone without a page in front. */
    var mayHear = false

    /** Shows a new photo. */
    var onPrint: (Photo) -> Unit = {}

    private val file = MemoryFile(File(context.filesDir, "memory.json"))
    private val engine = openEngine()
    private val scheduler = AlarmScheduler(context)
    private val notifications = Notifications(context, settings)
    private val ringer = Ringer(context, settings, notifications)
    private val worker = Executors.newSingleThreadExecutor()
    private val apps = Apps(context, worker)
    private val launcher = Launcher(context)
    private val music = MusicKeys(context)

    /** Something else on the phone plays music or a video. */
    var hasMusic = false
        private set
    private var musicCheck = 0L
    private var weatherCheck = 0L
    private var place = settings.place
    private val darkroom = Darkroom(context)
    private val voice = PetVoice(context)
    private val main = Handler(Looper.getMainLooper())
    val silencer = Silencer(AndroidSounds(context))
    private val session = Session(listener, silencer, object : Session.Events {
        override fun onWords(soFar: String) = listen(soFar)
        override fun onVoiceEnd() = think()
        override fun onNothing() {
            isHearingWords = false
            engine.listen("")
            changed()
        }
        override fun onSentence(texts: List<String>) = obey(texts)
        override fun isClear(words: String) = engine.isClear(words)
        override fun onEnd(reason: String) {
            endListening()
            say(reason)
        }
    }) { reason, code -> context.getString(reason, code) }
    private var hands: Hands? = null
    private val errands: Errands = Errands(::hands, Executors.newSingleThreadExecutor(), main::post, object : Errands.Report {
        override fun onQuestion(about: String?) {
            isGuess = false
            upcoming = about
            if (about != null) return countdown.start()
            countdown.stop()
            ask(null)
        }

        override fun onStep(step: Step?) {
            engine.setTask(step?.let(taskNames::of))
            changed()
        }

        override fun onFailure(text: String) = say(text)
        override fun onNotAllowed() = say(context.getString(R.string.hands_off))
        override fun onSent() = say(context.getString(R.string.sent))
    })
    private val taskNames = TaskNames(context)

    /** What happens in a moment, such as "Sending to Mom", unless the user stops it. */
    private var upcoming: String? = null
    val isSending get() = upcoming != null

    private val countdown = Countdown(
        isHeld = { isHearingWords || consulting > 0 },
        onTick = { seconds -> ask(context.getString(R.string.sending, upcoming, seconds)) },
        onZero = { errands.answer(true) },
        onGiveUp = { answer(false) },
    )
    private val forget: Runnable = Runnable {
        errands.forget()
        ask(null)
    }
    private val unmark: Runnable = Runnable { showMarks(emptyList()) }

    /** Something the user has to agree to first. */
    var question: String? = null
        private set

    /** Whether the [question] is "did you mean ...?". */
    private var isGuess = false

    /** What the [question] is about if it asks whether Gemini may see the screen. */
    private var waitingForEyes: (() -> Unit)? = null

    /** Numbers over the screen, to tap by voice. */
    var marks = emptyList<Mark>()
        private set

    private val wakeWords = WakeWords(context.assets.read("wake/pieces.txt").decodeToString())
    private val flashlight = Flashlight(context) {
        engine.setFlashlight(it)
        changed()
    }
    private val listeners = LinkedHashSet<() -> Unit>()

    init {
        applyOptions()
        settings.onChange = {
            changeAnimal()
            applyOptions()
            changePlace()
            changed()
        }
        scheduleNext()
    }

    /** [listener] runs after everything the user or a reminder changed. */
    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Moves the pet and its reminders on; the result is in [picture] and [speech]. */
    fun step(seconds: Float) {
        listenForMusic()
        lookOutside()
        val news = engine.step(seconds, isVisible, picture) ?: return
        val before = speech
        speech = news.speech
        news.unseen.forEach(notifications::showNote)
        news.ring?.let(ringer::start)
        speech?.takeIf { it != before && !it.isTicker && !isListening && !ringer.isRinging }
            ?.let { silencer.whenHeard { voice.speak(it.text, settings.voice) } }
        // Not while the microphone is on, nor over music.
        if (news.signature && settings.animalSounds && !isListening && !music.isPlaying) voice.play(character.signature)
        if (news.save) save()
        if (news.ring != null) listeners.toList().forEach { it() }
    }

    /** Looks up now and then whether music is playing, for the pet to dance to. */
    private fun listenForMusic() {
        val now = SystemClock.elapsedRealtime()
        if (!isVisible || now < musicCheck) return
        musicCheck = now + MUSIC_MILLIS
        val isPlaying = music.isPlaying && !isListening
        if (isPlaying != hasMusic) engine.setMusic(isPlaying)
        hasMusic = isPlaying
    }

    /** Presses a button of the music app, and sees soon whether that helped. */
    fun play(what: Music) {
        music.press(what)
        main.postDelayed({
            musicCheck = 0
            if (what == Music.PLAY && !music.isPlaying && !isListening) say(context.getString(R.string.no_music))
            changed()
        }, MUSIC_STARTS_MILLIS)
    }

    /** Asks for the weather now and then, only while the pet is there to show it. */
    private fun lookOutside() {
        val now = SystemClock.elapsedRealtime()
        val place = place ?: return
        if (!isVisible || now < weatherCheck) return
        weatherCheck = now + WEATHER_MILLIS
        worker.execute {
            val weather = forecast.now(place)
            main.post {
                if (weather == null) weatherCheck = now + WEATHER_AGAIN_MILLIS
                else if (place == this.place) act { engine.setWeather(weather, place.name) }
            }
        }
    }

    /** Shows how the weather is in the place called [name]. */
    private fun visit(name: String) {
        val (key, asked) = settings.mindKey to consultation
        engine.setTask(context.getString(R.string.task_weather, name))
        changed()
        thinker.execute {
            // Gemini knows that "Amazon" is hardly ever a village in Benin.
            val known = if (key.isEmpty()) null else runCatching { advisor.locate(key, name, Locale.getDefault().country) }.getOrNull()
            val found = if (known != null) Result.success(known) else forecast.find(name)
            val place = found.getOrNull()
            val weather = place?.let(forecast::now)
            main.post {
                engine.setTask(null)
                if (asked != consultation) return@post changed()
                if (weather != null) act { engine.visit(weather, place.name) }
                else say(context.getString(if (found.isSuccess && place == null) R.string.no_such_place else R.string.no_weather, name))
            }
        }
    }

    private fun changePlace() {
        if (settings.place == place) return
        place = settings.place
        weatherCheck = 0
        engine.setWeather(null, "")
    }

    /** Looks for the town called [name], or forgets it if that is empty. [onAnswer] gets null if there is none. */
    fun setTown(name: String, onAnswer: (Result<Place?>) -> Unit) {
        if (name.isBlank()) {
            settings.place = null
            return onAnswer(Result.success(null))
        }
        worker.execute {
            val answer = forecast.find(name)
            main.post {
                answer.getOrNull()?.let { settings.place = it }
                onAnswer(answer)
            }
        }
    }

    /** Checks the reminders after an alarm, a reboot or a clock change. */
    fun wake() {
        step(0f)
        scheduleNext()
    }

    fun status() = engine.status()

    fun save() {
        file.write(engine.memory())
        scheduleNext()
    }

    // Moving the pet.
    fun setScreen(area: Area, scale: Int) = engine.setScreen(area, scale)
    fun setBattery(percent: Int, charging: Boolean) = engine.setBattery(percent, charging)
    fun hold(on: Boolean) = engine.hold(on)
    fun grab(x: Float, y: Float) = engine.grab(x, y)
    fun drag(x: Float, y: Float) = engine.drag(x, y)
    fun release(vx: Float, vy: Float) = engine.release(vx, vy)
    fun peek() = act { engine.peek() }
    fun toggleSleep() = act { engine.toggleSleep() }

    /** A tap on the pet: silences it if it rings, pets it otherwise. */
    fun poke() = if (ringer.isRinging) dismiss() else if (isSending) answer(false) else act { engine.poke() }

    // Talking and playing.
    val isFlashlightOn get() = flashlight.isOn

    fun doTrick() = act { engine.trick() }
    fun greet() = act { engine.greet() }
    fun flipCoin() = act { engine.flipCoin() }
    fun say(text: String) = act { engine.say(text) }

    fun toggleFlashlight() {
        if (!flashlight.set(!flashlight.isOn)) say(context.getString(R.string.no_flashlight))
    }

    private var isHearing = false

    /** Somebody is in the middle of a sentence. */
    private var isHearingWords = false

    /** Listening to one sentence after the other. */
    val inSession get() = session.isOn && !session.isSingle

    /** True while the microphone belongs to a conversation. */
    val isListening get() = isHearing || session.isOn

    /** The names to wake up to in the model's spelling, or null to not listen. */
    val wakeWord get() = if (settings.wakeByName && !isListening) wakeWords.encode(settings.names) else null

    /** Returns false if the wake-word model cannot listen for these [names]. */
    fun rename(names: String): Boolean {
        val isUsable = wakeWords.encode(names) != null
        if (isUsable) settings.names = names.trim()
        return isUsable
    }

    fun aim() {
        darkroom.warmUp()
        act { engine.aim() }
    }

    /** The camera took [jpeg]: saves it, and shows a print of it. */
    fun develop(jpeg: ByteArray) {
        val stamp = if (settings.watermark) character.picture(PetPortrait.SITTING) else null
        darkroom.develop(jpeg, stamp, context.getString(animal.label)) { photo ->
            if (photo != null) onPrint(photo) else say(context.getString(R.string.photo_not_saved))
        }
        act {
            engine.say(context.getString(R.string.photo_taken))
            engine.snap()
        }
    }

    /** The voice stopped, but its words are not known yet. */
    private fun think() {
        engine.think()
        changed()
    }

    fun listen(words: String?) {
        if (words != null && !isListening) voice.stop()
        isHearing = words != null
        isHearingWords = !words.isNullOrBlank()
        if (isHearingWords && isSending) countdown.extend()
        engine.listen(words)
        changed()
    }

    fun obey(text: String) = obey(listOf(text))

    /**
     * Does what was said. [texts] are versions of the same sentence, the
     * likeliest first. Gemini helps with what the pet does not know, if the
     * user wants that.
     */
    fun obey(texts: List<String>) {
        isHearing = false
        isHearingWords = false
        // An answer to a question of Gemini's own is for Gemini, unless it is as clear as "stop".
        val isReply = isAdvisorAsking && question == null && texts.none(engine::isClear)
        // A yes to it counts as the user's own words, as they have heard the question.
        confirmed = asked.takeIf { isReply }
        asked = null
        isAdvisorAsking = false
        if (settings.mindKey.isNotEmpty() && (isReply || !engine.isSure(texts, appNames()))) {
            // One question less, where there is no doubt who has to answer it.
            if (settings.mindSees == true && phone() != null && (isReply && confirmed != null || AboutScreen.isLikely(texts.first()))) lookFor(texts) else consult(texts)
        } else {
            obeyAlone(texts)
        }
    }

    /** Uses one thread, and never two sentences at once. */
    private val thinker = Executors.newSingleThreadExecutor()
    private var isAdvisorAsking = false

    /** The question that Gemini asked about the screen, and the one that was just answered. */
    private var asked: String? = null
    private var confirmed: String? = null

    /** Goes up when the user says stop, so that late advice is not followed. */
    private var consultation = 0
    private var consulting = 0
        set(value) {
            field = value
            engine.ponder(value > 0)
            changed()
        }

    private fun consult(texts: List<String>) {
        if (isGuess) ask(null)
        engine.listen(null)
        consulting++
        val (key, asked) = settings.mindKey to consultation
        val (language, isSeeing) = replyLanguage() to (settings.mindSees == true)
        thinker.execute {
            val app = if (isSeeing) phone()?.app()?.let(apps::nameOf).orEmpty() else ""
            val advice = runCatching { advisor.ask(key, texts, language, timeNow(), SystemClock.elapsedRealtime(), app) }
            main.post {
                if (asked != consultation) return@post
                consulting--
                advice.onSuccess { follow(it, texts) }.onFailure {
                    val trouble = (it as? NoAdvice ?: throw it).trouble
                    // The pet does what it can by itself.
                    obeyAlone(texts)
                    if (trouble == Trouble.KEY) say(context.getString(MindForm.messageOf(trouble)))
                }
            }
        }
    }

    /**
     * Carries out what Gemini suggests, as if the user had said it, but never
     * takes it for the user's yes. A no it may pass on.
     */
    private fun follow(advice: Advice, texts: List<String>) {
        if (advice.commands.isEmpty()) {
            isAdvisorAsking = advice.say.endsWith("?")
            // Nothing at all means that it was not talking to the pet.
            if (advice.say.isNotEmpty()) readOut(advice.say)
            return
        }
        // Whatever is to be done by looking takes care of all that follows.
        val simple = advice.commands.takeWhile { !it.startsWith(LOOKING) }
        val task = advice.commands.getOrNull(simple.size)?.removePrefix(LOOKING)?.trim()
        val deeds = deedsOf(simple)
        if (isSending && Deed.Answer(false) in deeds) return answer(false)
        val steps = stepsOf(deeds)
        when {
            task != null -> withEyes {
                // It goes on from here, so an older one is not needed any more.
                errands.stop()
                begin(steps + pursue(texts, task), texts)
            }
            steps.isNotEmpty() -> begin(steps, texts)
            deeds.isEmpty() && settings.mindSees == true -> begin(listOf(pursue(texts, advice.commands.joinToString())), texts)
            deeds.isEmpty() -> obeyAlone(texts)
        }
    }

    /** What the pet understands of these [commands], in its own words. */
    private fun deedsOf(commands: List<String>): List<Deed> {
        val names = appNames()
        val known = commands.filter { engine.isSure(listOf(it), names) }
        return if (known.isEmpty()) emptyList() else act { known.flatMap { engine.obey(listOf(it), names) } }
    }

    /** What Gemini may have the pet do; a yes is only for the user to say. */
    private fun stepsOf(deeds: List<Deed>): List<Step> {
        val allowed = deeds.filterNot { it is Deed.Answer || it is Deed.Ask }
        if (allowed.any(::isAboutSound)) silencer.pause()
        val apps = apps.list()
        return allowed.flatMap { stepsOf(it, apps) }
    }

    /** Goes straight to the screen with [texts]. */
    private fun lookFor(texts: List<String>) {
        if (isGuess) ask(null)
        engine.listen(null)
        errands.stop()
        begin(listOf(pursue(texts, "")), texts)
    }

    private fun replyLanguage() = if (settings.language == SpokenLanguage.HINDI) "Hinglish in Latin letters" else "English"

    /** Lets Gemini find the way to what [texts] ask for, one look at the screen after the other. */
    private fun pursue(texts: List<String>, task: String, done: String? = null): Step.Pursue {
        val (key, goal) = settings.mindKey to texts.first()
        val briefing = JSONObject().put("reply_in", replyLanguage()).put("now", timeNow()).put("task", task).put("earlier", advisor.earlier())
        val mind = Mind { situation, picture ->
            fun next() = advisor.next(key, situation, picture)
            try {
                try {
                    next()
                } catch (e: NoAdvice) {
                    if (e.trouble != Trouble.BUSY) throw e
                    // Too many questions within a minute, or a crowded moment.
                    Thread.sleep(BUSY_MILLIS)
                    next()
                }
            } catch (e: NoAdvice) {
                throw CannotDo(context.getString(MindForm.messageOf(e.trouble)), isFinal = true)
            }
        }
        val pilot = Pilot(context, listOfNotNull(goal, confirmed).joinToString(". "), briefing, mind, ::understand) { outcome ->
            advisor.remember(goal, outcome.text, SystemClock.elapsedRealtime())
            main.post {
                isAdvisorAsking = outcome.isQuestion
                asked = outcome.text.takeIf { outcome.isQuestion }
                readOut(outcome.text)
            }
        }
        done?.let(pilot::note)
        return Step.Pursue(pilot)
    }

    /** The steps of a [command], for a thread that waits for them. */
    private fun understand(command: String): List<Step> =
        FutureTask { stepsOf(deedsOf(listOf(command)).filterNot { it == Deed.Stop || it is Deed.Session || it == Deed.Hide }) }
            .also(main::post).get()

    /** For when the pet's own way fails: Gemini may know another. */
    private fun rescue(texts: List<String>): Rescue? = if (settings.mindKey.isEmpty() || settings.mindSees == false) null else { reason ->
        val note = "tried it with fixed rules, which failed: $reason"
        if (settings.mindSees == true) pursue(texts, "", note)
        else null.also { main.post { withEyes { begin(listOf(pursue(texts, "", note)), texts) } } }
    }

    /** Does [act] if Gemini may see the screen, and otherwise asks the user first. */
    private fun withEyes(act: () -> Unit) {
        if (settings.mindSees == true) return act()
        ask(context.getString(R.string.mind_may_see))
        waitingForEyes = act
    }

    private fun timeNow() = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH).format(Date())

    /** Saves [key] if Gemini takes it, or forgets it if that is empty. [onAnswer] gets null if all is well. */
    fun setMindKey(key: String, onAnswer: (Trouble?) -> Unit) {
        val wanted = key.trim()
        if (wanted.isEmpty()) {
            settings.mindKey = ""
            return onAnswer(null)
        }
        thinker.execute {
            val trouble = try {
                advisor.ask(wanted, listOf("hello"), "English", timeNow(), SystemClock.elapsedRealtime())
                null
            } catch (e: NoAdvice) {
                e.trouble
            }
            advisor.forget()
            main.post {
                // Busy still means that the key is right.
                if (trouble == null || trouble == Trouble.BUSY) settings.mindKey = wanted
                onAnswer(trouble)
            }
        }
    }

    /** Does what was said as well as the pet understands it by itself. */
    private fun obeyAlone(texts: List<String>) {
        if (isGuess) ask(null)
        val apps = apps.list()
        val deeds = act { engine.obey(texts, apps.map { it.name }) }
        if (deeds.any(::isAboutSound)) silencer.pause()
        when (val only = deeds.singleOrNull()) {
            is Deed.Answer -> answer(only.yes)
            is Deed.Ask -> {
                // Two questions at once would be one too many.
                errands.forget()
                isGuess = true
                ask(only.text)
            }
            Deed.Stop -> stopErrands()
            // "Send it" also answers the question whether to send it.
            Deed.Use(Touch.Send) -> if (!errands.answer(true)) begin(listOf(Step.Use(Touch.Send)))
            else -> if (deeds.isNotEmpty()) begin(deeds.flatMap { stepsOf(it, apps) }, texts)
        }
        // "Stop" silences the sound too.
        if (ringer.isRinging && engine.status().ringing == null) ringer.stop()
    }

    private fun isAboutSound(deed: Deed) = when (deed) {
        is Deed.Use -> deed.touch in VOLUME
        is Deed.Play -> deed.music != Music.PAUSE
        is Deed.Open -> deed.launch is Launch.Play
        else -> false
    }

    private fun stepsOf(deed: Deed, apps: List<Apps.App>): List<Step> {
        val search = (deed as? Deed.Open)?.launch as? Launch.Search
        val app = search?.app?.let(apps::get)
        val name = app?.open?.component?.packageName
        if (search == null || name == null || launcher.canSearch(name)) return listOf(stepOf(deed, apps))
        // It has to be done by hand there.
        return listOf(Step.Do(opens = name, name = app.name) { open(app) }, Step.Find(search.text))
    }

    private fun stepOf(deed: Deed, apps: List<Apps.App>): Step = when (deed) {
        is Deed.OpenApp -> apps[deed.index].let { Step.Do(opens = it.open.component?.packageName, name = it.name) { open(it) } }
        is Deed.CloseApp -> deed.index?.let(apps::get).let { Step.Close(it?.open?.component?.packageName, it?.name) }
        is Deed.Flashlight -> Step.Do { if (!flashlight.set(deed.on)) say(context.getString(R.string.no_flashlight)) }
        is Deed.TakePhoto -> Step.Do { SnapActivity.open(context, deed.selfie) }
        is Deed.Weather -> Step.Do { visit(deed.place) }
        Deed.Hide -> Step.Do { settings.enabled = false }
        is Deed.Session -> Step.Do { if (deed.on) startListening() else stopListening() }
        is Deed.Answer -> Step.Do { answer(deed.yes) }
        is Deed.Ask -> Step.Do { ask(deed.text) }
        Deed.Stop -> Step.Do(act = ::stopErrands)
        is Deed.Use -> Step.Use(deed.touch)
        is Deed.Play -> Step.Do { play(deed.music) }
        is Deed.Open -> Step.Do { launcher.open(deed.launch, deed.launch.app?.let { apps[it].open.component?.packageName })?.let { say(context.getString(it)) } }
    }

    /**
     * Listens to a [single] sentence, or to one after the other. Whatever the
     * pet is still doing goes on. Needs the microphone, and the pet on the
     * screen to show that it is on.
     */
    fun startListening(single: Boolean = false) {
        if (inSession || !isVisible) return
        session.stop()
        voice.stop()
        apps.refresh()
        isHearing = true
        if (single) engine.listen("") else engine.setSession(true)
        // Everyone else lets go of the microphone first.
        changed()
        isHearing = false
        session.start(single)
        if (settings.mindKey.isNotEmpty()) advisor.warmUp()
        if (settings.voice != VoiceStyle.SILENT) voice.warmUp()
        changed()
    }

    fun stopListening() {
        if (!session.isOn) return
        val wasSession = inSession
        val wasSending = isSending
        session.stop()
        endListening()
        if (wasSession) {
            stopErrands()
            showMarks(emptyList())
            say(context.getString(if (wasSending) R.string.not_sent else R.string.session_over))
        }
    }

    private fun endListening() {
        isHearing = false
        isHearingWords = false
        engine.listen(null)
        engine.setSession(false)
        changed()
    }

    /** Shows [text] until it is answered, or for a while. */
    private fun ask(text: String?) {
        question = text
        if (text == null) isGuess = false
        waitingForEyes = null
        main.removeCallbacks(forget)
        if (text != null) main.postDelayed(forget, ANSWER_MILLIS)
        changed()
    }

    /** The names of the apps on this phone. */
    private fun appNames() = apps.list().map { it.name }

    /** Whether [heard], versions of one sentence, would do what [wanted] does. */
    fun understands(wanted: String, heard: List<String>) = engine.means(wanted, heard, appNames())

    fun teach(heard: String, meant: String) = act { engine.teach(heard, meant) }
    fun unteach(index: Int) = act { engine.unteach(index) }

    /** Answers the [question]. */
    fun answer(yes: Boolean) {
        waitingForEyes?.let { act ->
            ask(null)
            settings.mindSees = yes
            return if (yes) act() else say(context.getString(R.string.mind_stays_blind))
        }
        if (isGuess) return obeyAlone(listOf(if (yes) "yes" else "no"))
        if (errands.answer(yes) && !yes) say(context.getString(R.string.not_sent))
    }

    /** Whoever asks for something else, such as a better word, does not want it sent as it is. */
    private fun begin(steps: List<Step>, texts: List<String> = emptyList()) {
        if (isSending) say(context.getString(R.string.not_sent))
        if (waitingForEyes != null) ask(null)
        errands.start(steps, if (texts.isEmpty()) null else rescue(texts))
    }

    private fun stopErrands() {
        if (isSending) say(context.getString(R.string.not_sent))
        consultation++
        consulting = 0
        isAdvisorAsking = false
        errands.stop()
    }

    /** The pet's hands, or null without Android's permission. Called on the worker's thread. */
    private fun hands(pause: (Long) -> Unit): Hands? {
        val phone = phone()
        if (phone == null) hands = null
        else if (hands?.phone !== phone) {
            hands = Hands(context, phone, pause, { main.post { showMarks(it) } }, { main.post { readOut(it) } })
        }
        return hands
    }

    private fun showMarks(marks: List<Mark>) {
        this.marks = marks
        engine.setNumbers(marks.isNotEmpty())
        main.removeCallbacks(unmark)
        if (marks.isNotEmpty()) main.postDelayed(unmark, MARKS_MILLIS)
        changed()
    }

    /** Lets the user hear a [style] of voice before choosing it. */
    fun tryVoice(style: VoiceStyle, onDone: () -> Unit) = voice.speak(context.getString(R.string.voice_sample), style, onDone)

    /** Whether the voice heard last was only a stand-in, as the chosen one is not on the phone. */
    val isVoiceMissing get() = voice.isMissing

    /** Aloud too, unless the pet is silent. The microphone waits meanwhile. */
    private fun readOut(text: String) {
        say(text)
        if (settings.voice == VoiceStyle.SILENT) return
        // What it was still reading would otherwise open the microphone when it ends.
        voice.stop()
        session.hush(true)
        val listenAgain = Runnable { session.hush(false) }
        main.postDelayed(listenAgain, LONGEST_SPEECH_MILLIS)
        silencer.whenHeard {
            voice.speak(text, settings.voice) {
                main.removeCallbacks(listenAgain)
                listenAgain.run()
            }
        }
    }

    private fun open(app: Apps.App) = try {
        context.startActivity(app.open)
    } catch (e: ActivityNotFoundException) {
        Log.w("Deskpet", "It was just uninstalled", e)
        say(context.getString(R.string.cannot_open))
    }

    // Reminders.
    fun preview(text: String) = engine.preview(text)
    fun add(text: String) = act { engine.add(text) }
    fun startTimer(minutes: Int) = act { engine.startTimer(minutes) }
    fun remove(index: Int) = act { engine.remove(index) }
    fun togglePomodoro() = act { engine.togglePomodoro() }
    fun toggleStopwatch() = act { engine.toggleStopwatch() }

    fun dismiss() = act {
        ringer.stop()
        engine.dismiss()
    }

    fun snooze() = act {
        ringer.stop()
        engine.snooze()
    }

    private fun <T> act(action: () -> T): T = action().also {
        save()
        changed()
    }

    private fun changed() {
        step(0f)
        listeners.toList().forEach { it() }
    }

    private fun changeAnimal() {
        if (settings.animal == animal) return
        animal = settings.animal
        character = Character(context.assets, animal.id)
        engine.change(character.manifest, character.sheet)
    }

    private fun applyOptions() = engine.setOptions(settings.paused, settings.stayWhereDropped)

    private fun scheduleNext() = engine.status().let { scheduler.schedule(it.dueMillis, it.dueIsAlarm) }

    private fun openEngine() = try {
        Engine(character.manifest, character.sheet, file.read())
    } catch (e: IllegalArgumentException) {
        Log.e("Deskpet", "Starting fresh, the old memory is kept aside", e)
        file.setAside()
        Engine(character.manifest, character.sheet, "")
    }

    private companion object {
        /** How advisor.txt begins what needs a look at the screen. */
        const val LOOKING = "on the screen:"
        val VOLUME = listOf(Touch.Key.VOLUME_UP, Touch.Key.VOLUME_DOWN, Touch.Key.MUTE, Touch.Key.UNMUTE).map(Touch::Press)
        const val BUSY_MILLIS = 2_000L
        const val MUSIC_MILLIS = 5_000L
        const val MUSIC_STARTS_MILLIS = 2_000L
        const val WEATHER_MILLIS = 30 * 60_000L
        const val WEATHER_AGAIN_MILLIS = 5 * 60_000L
        const val ANSWER_MILLIS = 60_000L
        const val MARKS_MILLIS = 30_000L
        const val LONGEST_SPEECH_MILLIS = 45_000L
    }
}
