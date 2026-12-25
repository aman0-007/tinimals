package app.deskpet.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.alarm.AlarmScheduler
import app.deskpet.alarm.Notifications
import app.deskpet.alarm.Ringer
import app.deskpet.device.Agenda
import app.deskpet.device.Apps
import app.deskpet.device.Flashlight
import app.deskpet.device.Forecast
import app.deskpet.device.Launcher
import app.deskpet.device.MusicKeys
import app.deskpet.device.Place
import app.deskpet.camera.Album
import app.deskpet.camera.Darkroom
import app.deskpet.camera.Photo
import app.deskpet.camera.SnapActivity
import app.deskpet.camera.smallCopy
import app.deskpet.hands.Errands
import app.deskpet.hands.Hands
import app.deskpet.hands.HandsService
import app.deskpet.hands.Mark
import app.deskpet.hands.Question
import app.deskpet.inbox.Caller
import app.deskpet.inbox.Inbox
import app.deskpet.inbox.InboxService
import app.deskpet.inbox.Notice
import app.deskpet.mind.Attention
import app.deskpet.hands.Phone
import app.deskpet.hands.Step
import app.deskpet.hands.Rescue
import app.deskpet.hands.Pilot
import app.deskpet.hands.Mind
import app.deskpet.hands.CannotDo
import app.deskpet.hands.Chats
import app.deskpet.hands.Progress
import app.deskpet.hands.TaskNames
import app.deskpet.hands.inWords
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
import app.deskpet.inbox.Way
import app.deskpet.pet.HomeView
import app.deskpet.road.Atlas
import app.deskpet.road.Guide
import app.deskpet.road.RoadActivity
import app.deskpet.voice.SpokenLanguage
import app.deskpet.voice.VoiceStyle
import app.deskpet.voice.WakeWords
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import org.json.JSONArray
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
    atlas: Atlas = Atlas(),
    private val clock: () -> Long = System::currentTimeMillis,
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
            if (value) isDeaf = false else errands.forget()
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
    private val agenda = Agenda(context)
    private val music = MusicKeys(context)

    /** Something else on the phone plays music or a video. */
    var hasMusic = false
        private set
    private var wasPlaying = false
    private var musicCheck = 0L
    private var weatherCheck = 0L
    private var place = settings.place
    private val darkroom = Darkroom(context)
    private val album = Album(context)

    /** Waits for the photo that is being taken, and gets the reason if there is none. */
    private var onPhoto: ((trouble: String?) -> Unit)? = null

    /** Closes the camera, while it counts down. */
    var cancelPhoto: (() -> Unit)? = null
    private val voice = PetVoice(context)
    private val main = Handler(Looper.getMainLooper())
    val silencer = Silencer(AndroidSounds(context))
    private val session = Session(listener, silencer, object : Session.Events {
        override fun onWords(soFar: String) {
            if (isIgnored(listOf(soFar))) return
            if (isMeant(soFar)) return listen(soFar)
            // Other people's talk is not worth a bubble.
            isHearingWords = true
        }
        override fun onVoiceEnd() = think()
        override fun onNothing() {
            isHearingWords = false
            engine.listen("")
            changed()
        }
        override fun onSentence(texts: List<String>) = hear(texts)
        override fun onTrouble(reason: String) = say(reason)
        override fun isClear(words: String) = engine.isClear(words)
        override fun onEnd(reason: String) {
            isDeaf = true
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

        override fun onStep(step: Step?, progress: Progress?) {
            engine.setTask(step?.let { taskNames.of(it, progress) })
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

    /** What to do with the yes or no to a [question] of the pet's own. */
    private var onAnswer: ((Boolean) -> Unit)? = null

    /** Numbers over the screen, to tap by voice. */
    var marks = emptyList<Mark>()
        private set

    private val wakeWords = WakeWords(context.assets.read("wake/pieces.txt").decodeToString())
    private val flashlight = Flashlight(context) {
        engine.setFlashlight(it)
        changed()
    }
    private val listeners = LinkedHashSet<() -> Unit>()

    /** Leads the way without a map app. */
    val guide = Guide(object : Guide.Events {
        override fun onWay(lines: List<String>) = follow(Way(lines, null))
        override fun onFound(place: String, summary: String) {
            engine.setTask(null)
            readOut(context.getString(R.string.road_found, place, summary.replace(" · ", ", ")))
        }
        override fun onNewWay() = readOut(context.getString(R.string.road_new_way))
        override fun onTrouble(reason: Int, place: String) = readOut(context.getString(reason, place))
        override fun onEnd() {
            engine.setTask(null)
            follow(null)
        }
    }, Executors.newSingleThreadExecutor(), { main.post(it) }, atlas)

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
        val news = engine.step(seconds, isVisible, picture)
        if (picture.guest < 0) guest = null
        if (news == null) return
        val before = speech
        speech = news.speech
        if (news.due.isNotEmpty()) {
            due += news.due
            main.post(follow)
        }
        if (news.wantsCompany && settings.guests) main.post(::invite)
        news.unseen.forEach(notifications::showNote)
        news.ring?.let {
            ringer.start(it)
            // After the chime.
            if (it.isAloud) main.postDelayed({ if (ringer.isRinging) speakOver(it.text) }, CHIME_MILLIS)
        }
        speech?.takeIf { it != before && !it.isTicker && !isListening && !ringer.isRinging }
            ?.let { silencer.whenHeard { voice.speak(it.text, settings.voice) } }
        if (news.aloud && inSession && !ringer.isRinging) speech?.let { speakOver(it.text) }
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
        // The microphone's chime counts as music for a moment.
        val before = wasPlaying
        wasPlaying = music.isPlaying
        val isPlaying = wasPlaying && (before || !isListening)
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
    fun setScreen(area: Area, scale: Int) {
        engine.setScreen(area, scale)
        screen = area to scale
        placeHome()
    }

    /** The screen, and how large a sprite pixel is on it. */
    private var screen: Pair<Area, Int>? = null

    private fun placeHome() {
        val (area, scale) = screen ?: return
        val isRight = settings.home == HomePlace.RIGHT
        val bed = if (isRight) area.right - HomeView.CUSHION * scale else area.left + HomeView.CUSHION * scale
        engine.setHome(bed.takeIf { settings.home != HomePlace.NONE }, isRight, settings.homeAlways)
    }

    fun setBattery(percent: Int, charging: Boolean) = engine.setBattery(percent, charging)
    fun hold(on: Boolean) = engine.hold(on)
    fun grab(x: Float, y: Float) = engine.grab(x, y)
    fun drag(x: Float, y: Float) = engine.drag(x, y)
    fun release(vx: Float, vy: Float) = engine.release(vx, vy)
    fun peek() = act { engine.peek() }
    fun toggleSleep() = act { engine.toggleSleep() }

    /** A tap on the pet: silences it if it rings, pets it otherwise. */
    fun poke() = if (ringer.isRinging) dismiss() else if (isSending) answer(false) else act { engine.poke() }

    // Friends, and what the pet feels of the phone.

    /** The other pet that is here now. */
    var guest: Character? = null
        private set
    private var guestName = ""

    /** Another pet comes to play. */
    fun invite() {
        if (guest != null || !isVisible) return
        val other = Animal.entries.filter { it != animal }.random()
        val character = Character(context.assets, other.id)
        guest = character
        guestName = context.getString(other.label)
        act { engine.receive(character.manifest, character.sheet) }
    }

    fun pokeGuest() = say(context.getString(R.string.guest_says, guestName))
    fun sendGuestHome() = act { engine.sendGuestHome() }
    fun shake() = act { engine.shake() }
    fun dazzle() = act { engine.dazzle() }

    // On the road.
    private var way: Way? = null

    /** How the map app draws the next turn. */
    val turn get() = way?.turn?.takeIf { speech?.isWay == true }

    /** Looks for [place] and leads there, once it knows where the phone is. */
    fun depart(place: String, vehicle: Vehicle) {
        guide.depart(place, vehicle)
        settings.vehicle = vehicle
        engine.setTask(context.getString(R.string.road_looking, place))
        changed()
    }

    /** What the map app says about the way, or null once that is over. */
    fun onWay(way: Way?) {
        if (!guide.isOn) follow(way)
    }

    private fun follow(way: Way?) {
        if (way == null && this.way == null) return changed()
        this.way = way
        showWay()
        changed()
    }

    private fun showWay() {
        val shown = way?.takeIf { settings.ridesAlong || guide.isOn }
        // The user may have put the phone into a pocket.
        engine.setRoute(shown?.lines.orEmpty(), settings.vehicle, settings.saysTurns && (isVisible || guide.isOn), shown?.turn != null)
    }

    /** Leads to a place, or has Maps do it and says how the pet gets to know the way if it does not yet. */
    private fun lead(way: Launch.Directions): Int? {
        val vehicle = way.by ?: settings.vehicle
        if (settings.leads && !way.maps) {
            RoadActivity.open(context, way.text, vehicle)
            return null
        }
        guide.end()
        settings.vehicle = vehicle
        return launcher.lead(way.text, vehicle) ?: R.string.road_needs_access.takeIf { settings.ridesAlong && !InboxService.isAllowed(context) }
    }

    private fun endRoute() = say(context.getString(if (guide.isOn) R.string.road_ended else if (way != null) R.string.road_ends_in_maps else R.string.road_none)).also { guide.end() }

    // Talking and playing.
    val isFlashlightOn get() = flashlight.isOn

    fun doTrick() = act { engine.trick() }
    fun greet() = act { engine.greet() }
    fun flipCoin() = act { engine.flipCoin() }
    fun rollDie() = act { engine.rollDie() }
    fun playHands() = play { engine.playHands() }
    fun guessNumber() = play { engine.guessNumber() }
    fun tellFortune() = act { engine.tellFortune() }

    /** These need the user's voice. */
    private fun play(game: () -> Unit) {
        lastTalk = SystemClock.elapsedRealtime()
        act(game)
        if (!isListening && mayHear) startListening()
    }
    fun say(text: String) = act { engine.say(text) }

    fun toggleFlashlight() {
        if (!flashlight.set(!flashlight.isOn)) say(context.getString(R.string.no_flashlight))
    }

    private var isHearing = false

    /** Somebody is in the middle of a sentence. */
    private var isHearingWords = false

    /** Listening to one sentence after the other. */
    val inSession: Boolean get() = session.isOn && !session.isSingle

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
            if (photo == null) return@develop onNoPhoto(context.getString(R.string.photo_not_saved))
            album.keep(photo.uri)
            onPrint(photo)
            endPhoto(null)
        }
        act {
            engine.say(context.getString(R.string.photo_taken))
            engine.snap()
        }
    }

    fun onNoPhoto(trouble: String) {
        // Whoever waits for it tells the user.
        if (!endPhoto(trouble)) say(trouble)
    }

    private fun endPhoto(trouble: String?): Boolean {
        val wait = onPhoto ?: return false
        onPhoto = null
        wait(trouble)
        return true
    }

    /** Ends once the photo is saved, so that the next step can use it. */
    private fun takePhoto(selfie: Boolean) = Step.Wait(if (selfie) "take a selfie" else "take a photo", context.getString(R.string.no_photo_then)) { onEnd ->
        onPhoto = onEnd
        SnapActivity.open(context, selfie)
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
        // Three seconds are too short to wait for the end of the sentence.
        if (cancelPhoto != null && words.orEmpty().lowercase().split(' ').last().trim('.', '!') in STOP_WORDS) {
            stopErrands()
            stoppedAt = SystemClock.elapsedRealtime()
        }
        engine.listen(words)
        changed()
    }

    /** When it stopped before the end of a sentence, which must not stop something else too. */
    private var stoppedAt = -STOPPING_MILLIS

    /** When the user last talked with the pet, or it asked something. */
    private var lastTalk = -ATTENTION_MILLIS

    /** Whether the user focuses, and says something else than to end that. Only what is still going on can be stopped. */
    private fun isIgnored(texts: List<String>) = !isWorking && question == null && engine.ignores(texts)

    /** Whether [sentence] is for the pet, and not one for somebody else in the room. */
    private fun isMeant(sentence: String) = !inSession || question != null || isAdvisorAsking || errands.isBusy ||
        SystemClock.elapsedRealtime() - lastTalk < ATTENTION_MILLIS || Attention.isFor(sentence, settings.names)

    /** A sentence from the microphone, which may be about anything while it is always on. */
    private fun hear(texts: List<String>) {
        if (isIgnored(texts)) {
            // In a session it just keeps quiet, but whoever calls it should know why.
            if (!inSession) {
                listen(null)
                say(context.getString(R.string.focus_is_on))
            }
            return
        }
        val isKnown = engine.isSure(texts, appNames())
        if (!isKnown && texts.none(::isMeant)) {
            isHearing = false
            isHearingWords = false
            engine.listen("")
            return changed()
        }
        // What is only overheard within that time does not make it any longer.
        if (isKnown || Attention.isFor(texts.first(), settings.names)) lastTalk = SystemClock.elapsedRealtime()
        obey(texts)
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
        val known = if (settings.mindKnows == true) engine.status().facts else emptyList()
        thinker.execute {
            val app = if (isSeeing) phone()?.app()?.let(apps::nameOf).orEmpty() else ""
            val advice = runCatching { advisor.ask(key, texts, language, timeNow(), SystemClock.elapsedRealtime(), app, known) }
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
        // Whatever is to be done by looking takes care of all that follows, and so it does where the pet knows no command.
        val names = appNames()
        val simple = advice.commands.takeWhile { !it.startsWith(LOOKING) && engine.isSure(listOf(it), names) }
        val rest = advice.commands.drop(simple.size)
        val deeds = deedsOf(simple)
        if (isSending && Deed.Answer(false) in deeds) return answer(false)
        val steps = stepsOf(deeds)
        // Without permission, it only asks for that if something would be left half done.
        val mayLook = rest.any { it.startsWith(LOOKING) } || settings.mindSees ?: steps.isNotEmpty()
        val task = rest.takeIf { it.isNotEmpty() && mayLook }?.joinToString(", then ") { it.removePrefix(LOOKING).trim() }
        when {
            task != null -> withEyes {
                // It goes on from here, so an older one is not needed any more.
                errands.stop()
                begin(steps + pursue(texts, task, simple), texts)
            }
            steps.isNotEmpty() -> begin(steps, texts)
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

    /**
     * Lets Gemini find the way to what [texts] ask for, one look at the screen after the
     * other, once the parts in [done] have happened. [trouble] is what went wrong before.
     */
    private fun pursue(texts: List<String>, task: String, done: List<String> = emptyList(), trouble: String? = null): Step.Pursue {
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
        pilot.resume(done, trouble)
        return Step.Pursue(pilot)
    }

    /** The steps of a [command], for a thread that waits for them. */
    private fun understand(command: String): List<Step> =
        FutureTask { stepsOf(deedsOf(listOf(command)).filterNot { it is Deed.Stop || it is Deed.Session || it == Deed.Hide || it is Deed.Reply || it is Deed.Call || it is Deed.Do || it is Deed.LookAt }) }
            .also(main::post).get()

    /** For when the pet's own way fails: Gemini may know another. */
    private fun rescue(texts: List<String>): Rescue? = if (settings.mindKey.isEmpty() || settings.mindSees == false) null else { reason, done ->
        val words = done.mapNotNull { it.inWords }
        if (settings.mindSees == true) pursue(texts, "", words, reason)
        else null.also { main.post { withEyes { begin(listOf(pursue(texts, "", words, reason)), texts) } } }
    }

    /** Does [act] if Gemini may see the screen, and otherwise asks the user first. */
    private fun withEyes(act: () -> Unit) {
        if (settings.mindSees == true) return act()
        askUser(R.string.mind_may_see) { yes ->
            settings.mindSees = yes
            if (yes) act() else say(context.getString(R.string.mind_stays_blind))
        }
    }

    private fun askUser(@StringRes question: Int, onAnswer: (Boolean) -> Unit) = askUser(context.getString(question), onAnswer)

    /** Asks something that is not about an errand. */
    private fun askUser(question: String, onAnswer: (Boolean) -> Unit) {
        ask(question)
        this.onAnswer = onAnswer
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
            is Deed.Stop -> stop(only.isDone)
            // Without a chat in front, the last message is the one that came last.
            Deed.Use(Touch.ReadLast) -> if (inbox.unheard().any { it.isMessage } && phone()?.app()?.let(Chats::isChat) != true) readNews() else begin(listOf(Step.Use(Touch.ReadLast)), texts)
            is Deed.Do -> obey(only.text)
            // "Send it" also answers the question whether to send it.
            Deed.Use(Touch.Send) -> if (!errands.answer(true)) begin(listOf(Step.Use(Touch.Send)))
            null -> if (deeds.isEmpty()) askAboutFacts() else begin(deeds.flatMap { stepsOf(it, apps) }, texts)
            else -> begin(stepsOf(only, apps), texts)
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
        is Deed.TakePhoto -> takePhoto(deed.selfie)
        is Deed.Weather -> Step.Do { visit(deed.place) }
        Deed.Hide -> Step.Do { settings.enabled = false }
        is Deed.Session -> Step.Do { if (deed.on) startListening() else stopListening() }
        is Deed.Answer -> Step.Do { answer(deed.yes) }
        is Deed.Ask -> Step.Do { ask(deed.text) }
        is Deed.Stop -> Step.Do { stop(deed.isDone) }
        is Deed.Use -> Step.Use(deed.touch)
        is Deed.Play -> Step.Do { play(deed.music) }
        is Deed.Inbox -> Step.Do { if (deed.important) sumUp() else readNews() }
        is Deed.Reply -> reply(deed.text)
        is Deed.Do -> Step.Do { obey(deed.text) }
        Deed.Invite -> Step.Do(act = ::invite)
        Deed.EndRoute -> Step.Do(act = ::endRoute)
        Deed.Brief -> Step.Do(act = ::brief)
        is Deed.Agenda -> Step.Do { tellAgenda(deed.tomorrow) }
        is Deed.LookAt -> Step.Do { lookAt(deed.question) }
        is Deed.LookUp -> Step.Do { lookUp(deed.question) }
        is Deed.Call -> Step.Do { takeCall(deed.pickUp) }
        is Deed.Open -> Step.Do {
            val launch = deed.launch
            val trouble = if (launch is Launch.Directions) lead(launch) else launcher.open(launch, launch.app?.let { apps[it].open.component?.packageName })
            trouble?.let { say(context.getString(it)) }
        }
    }

    /** It gave up listening, as this phone cannot do it. */
    private var isDeaf = false

    /** While there is a call, which needs the microphone. */
    var isInCall = false
        set(value) {
            if (field == value) return
            field = value
            if (value) pauseListening() else resumeListening()
        }

    /** While another page of the app needs the microphone. */
    var isLent = false
        set(value) {
            field = value
            if (value) pauseListening() else resumeListening()
        }

    /**
     * Listens to a [single] sentence, or to one after the other until the user
     * says stop. Whatever the pet is still doing goes on. Needs the microphone,
     * and the pet on the screen to show that it is on.
     */
    fun startListening(single: Boolean = false) {
        if (!single) {
            isDeaf = false
            lastTalk = SystemClock.elapsedRealtime()
            if (!settings.listening) settings.listening = true
        }
        openEars(single)
    }

    /** Listens on after a break, unless the user has said stop. */
    fun resumeListening() {
        if (settings.listening && mayHear && isVisible && !isInCall && !isLent && !isDeaf && !isListening) openEars()
    }

    private fun openEars(single: Boolean = false) {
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

    /** The user wants it to stop. */
    fun stopListening() {
        val (wasSession, wasSending) = inSession to isSending
        if (settings.listening) settings.listening = false
        pauseListening()
        if (wasSession) say(context.getString(if (wasSending) R.string.not_sent else R.string.session_over))
    }

    /** Until [resumeListening]. */
    fun pauseListening() {
        if (!session.isOn) return
        val wasSession = inSession
        session.stop()
        endListening()
        if (!wasSession) return
        stopErrands()
        showMarks(emptyList())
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
        onAnswer = null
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
    fun unnote(index: Int) = act { engine.unnote(index) }

    /** What the user's own rules ask for, and was not started yet. */
    private val due = ArrayDeque<String>()
    private val follow: Runnable = Runnable { followRules() }

    /** One after the other, and never in the middle of something else. */
    private fun followRules() {
        main.removeCallbacks(follow)
        if (due.isEmpty()) return
        if (isFree() && isVisible) obey(due.removeFirst())
        if (due.isNotEmpty()) main.postDelayed(follow, NEWS_AGAIN_MILLIS)
    }

    private fun isFree() = !isHearingWords && question == null && !errands.isBusy && consulting == 0 && !isInCall && caller == null && !ringer.isRinging

    fun onWifi() = act { engine.joinWifi() }

    /** Tells what today brings. */
    private fun brief() {
        val words = mutableListOf(engine.briefing())
        tellAppointments(LocalDate.now()) { appointments ->
            words += appointments
            val count = inbox.unheard().count { it.isMessage }
            if (count > 0) words += context.resources.getQuantityString(R.plurals.messages_wait, count, count)
            readOut(words.joinToString("\n"))
        }
    }

    private fun tellAgenda(isTomorrow: Boolean) {
        if (!agenda.isAllowed) return say(context.getString(R.string.calendar_off))
        tellAppointments(LocalDate.now().plusDays(if (isTomorrow) 1 else 0)) {
            readOut(it.ifEmpty { listOf(context.getString(if (isTomorrow) R.string.free_tomorrow else R.string.free_today)) }.joinToString("\n"))
        }
    }

    private fun tellAppointments(day: LocalDate, tell: (List<String>) -> Unit) = worker.execute {
        val all = agenda.on(day).take(MOST_READ).map { if (it.at == null) it.title else context.getString(R.string.appointment, "%02d:%02d".format(it.at.hour, it.at.minute), it.title) }
        main.post { tell(all) }
    }

    /** Has Gemini look through the camera, if the user allows that. */
    private fun lookAt(question: String) {
        if (settings.mindKey.isEmpty()) return say(context.getString(R.string.needs_mind))
        if (settings.mindLooks != true) return askUser(R.string.mind_may_look) { yes ->
            settings.mindLooks = yes
            if (yes) lookAt(question) else say(context.getString(R.string.not_looking))
        }
        SnapActivity.open(context, selfie = false, question.ifEmpty { "What is this?" })
    }

    /** Answers [question] about what the camera saw. The photo is not kept. */
    fun examine(jpeg: ByteArray, question: String) {
        act { engine.snap() }
        think({ key, language -> advisor.look(key, question, smallCopy(jpeg), language) }) { say(context.getString(if ((it as? NoAdvice)?.trouble == Trouble.OFFLINE) R.string.mind_offline else R.string.mind_busy)) }
    }

    /** Has Gemini search the internet, or else opens a search. */
    private fun lookUp(question: String) {
        val search = { launcher.open(Launch.Search(question, null), null)?.let { say(context.getString(it)) } }
        if (settings.mindKey.isEmpty()) search() else think({ key, language -> advisor.lookUp(key, question, language, timeNow()) }) { search() }
    }

    /** Asks Gemini for something to read out. */
    private fun think(ask: (key: String, language: String) -> String, onFailure: (Throwable) -> Unit) {
        val (key, language) = settings.mindKey to replyLanguage()
        val asked = consultation
        consulting++
        thinker.execute {
            val said = runCatching { ask(key, language) }
            main.post {
                if (asked != consultation) return@post
                consulting--
                said.onSuccess(::readOut).onFailure(onFailure)
            }
        }
    }

    /** Asks once whether Gemini may know what the user has told the pet. */
    private fun askAboutFacts() {
        if (settings.mindKey.isEmpty() || settings.mindKnows != null || question != null || engine.status().facts.isEmpty()) return
        askUser(R.string.mind_may_know) { yes ->
            settings.mindKnows = yes
            say(context.getString(if (yes) R.string.mind_knows_now else R.string.inbox_stays_here))
        }
    }

    /** Answers the [question]. */
    fun answer(yes: Boolean) {
        onAnswer?.let {
            ask(null)
            return it(yes)
        }
        if (isGuess) return obeyAlone(listOf(if (yes) "yes" else "no"))
        if (errands.answer(yes)) {
            if (!yes) say(context.getString(R.string.not_sent))
        } else if (!yes && isWorking) {
            stop(isDone = true)
        }
    }

    /** Whoever asks for something else, such as a better word, does not want it sent as it is. */
    private fun begin(steps: List<Step>, texts: List<String> = emptyList()) {
        if (isSending) say(context.getString(R.string.not_sent))
        if (onAnswer != null) ask(null)
        errands.start(steps, if (texts.isEmpty()) null else rescue(texts))
    }

    private val isWorking get() = errands.isBusy || consulting > 0 || cancelPhoto != null

    /** Ends what the user most likely means: a task, a question, or else the timer, unless that [isDone]. */
    private fun stop(isDone: Boolean) {
        val isCertain = isWorking || question != null || isAdvisorAsking
        val isSilent = isSending || cancelPhoto != null || !isWorking
        stopErrands()
        when {
            isCertain -> {
                ask(null)
                if (!isSilent) say(context.getString(R.string.stopped))
            }
            !isDone && SystemClock.elapsedRealtime() - stoppedAt > STOPPING_MILLIS -> act { engine.stopClock() }
        }
    }

    private fun stopErrands() {
        if (isSending) say(context.getString(R.string.not_sent))
        consultation++
        consulting = 0
        isAdvisorAsking = false
        errands.stop()
        // Nobody waits for the photo any more.
        onPhoto = null
        cancelPhoto?.invoke()
    }

    /** The pet's hands, or null without Android's permission. Called on the worker's thread. */
    private fun hands(pause: (Long) -> Unit): Hands? {
        val phone = phone()
        if (phone == null) hands = null
        else if (hands?.phone !== phone) {
            hands = Hands(context, phone, pause, { main.post { showMarks(it) } }, { main.post { readOut(it) } }, album)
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

    // Messages and calls.

    private val inbox = Inbox()
    private val announce: Runnable = Runnable { announce() }

    /** New messages that the user was not told about yet. */
    private val untold = LinkedHashSet<String>()
    private var caller: Caller? = null

    /** Something that was there already. */
    fun keepNotice(notice: Notice) {
        inbox.add(notice)
    }

    /** Something new. If it [isQuiet], the user is told only when asking for it. */
    fun onNotice(notice: Notice, isQuiet: Boolean) {
        if (!inbox.add(notice) || !notice.isMessage || isQuiet || settings.news == NewsStyle.OFF || !isVisible) return
        untold += notice.key
        // Many come in several parts.
        main.removeCallbacks(announce)
        main.postDelayed(announce, NEWS_MILLIS)
    }

    fun dropNotice(key: String) {
        untold -= key
        inbox.remove(key)
    }

    fun forgetNotices() {
        untold.clear()
        inbox.clear()
        caller = null
    }

    /** Tells who wrote, as soon as that does not interrupt anything. */
    private fun announce() {
        val news = inbox.find(untold).filterNot { it.app == phone()?.app() }
        if (news.isEmpty() || !isVisible) return untold.clear()
        if (status().isFocusing) {
            main.postDelayed(announce, NEWS_AFTER_FOCUS_MILLIS)
            return
        }
        if (!isFree()) {
            main.postDelayed(announce, NEWS_AGAIN_MILLIS)
            return
        }
        untold.clear()
        if (settings.news == NewsStyle.READ) return read(news)
        val about = news.singleOrNull()?.let { context.getString(R.string.wrote_one, it.from, it.appName) }
            ?: context.getString(R.string.wrote_many, news.map { it.from }.distinct().take(MOST_NAMES).joinToString())
        askUser(about) { yes -> if (yes) read(news) else inbox.markHeard(news) }
        speakOver(about)
    }

    /** Reads out what the user has not heard yet. */
    private fun readNews() {
        if (!InboxService.isAllowed(context) && inbox.unheard().isEmpty()) return say(context.getString(R.string.inbox_off))
        val all = inbox.unheard()
        if (all.isEmpty()) readOut(context.getString(R.string.inbox_empty)) else read(all)
    }

    private fun read(news: List<Notice>) {
        val now = news.take(MOST_READ)
        inbox.markHeard(now)
        val words = now.map { context.getString(R.string.says_on, it.from, it.appName, it.texts.joinToString(". ").take(LONGEST_NOTICE)) }
        val rest = news.size - now.size
        readOut((words + listOfNotNull(context.getString(R.string.more_notices, rest).takeIf { rest > 0 })).joinToString("\n"))
        lastTalk = SystemClock.elapsedRealtime()
    }

    /** Has Gemini tell what matters, if the user allows that. */
    private fun sumUp() {
        val all = inbox.unheard()
        if (all.isEmpty() || settings.mindKey.isEmpty()) return readNews()
        if (settings.mindReads != true) return askUser(R.string.inbox_may_read) { yes ->
            settings.mindReads = yes
            if (yes) sumUp() else say(context.getString(R.string.inbox_stays))
        }
        val notices = JSONArray(all.map { JSONObject().put("app", it.appName).put("from", it.from).put("texts", JSONArray(it.texts)) })
        think({ key, language -> advisor.sumUp(key, notices, language) }) { readNews() }
    }

    /** Answers the last message without opening its app, unless that chat is open anyway. */
    private fun reply(text: String): Step {
        val to = inbox.toAnswer(SystemClock.elapsedRealtime())?.takeIf { it.app != phone()?.app() }
        val send = to?.reply ?: return when {
            phone()?.app()?.let(Chats::isChat) == true -> Step.Do { begin(listOf(Step.Use(Touch.Type(text)), Step.Use(Touch.Send))) }
            else -> Step.Do { say(context.getString(R.string.nobody_to_answer)) }
        }
        return Step.Agree(Question(context.getString(R.string.reply_about, text, to.from)) {
            if (!send(text)) throw CannotDo(context.getString(R.string.cannot_reply))
        })
    }

    /** Somebody calls, or null once that is over. */
    fun onCall(caller: Caller?) {
        this.caller = caller ?: return run { this.caller = null }
        if (!settings.announceCalls || !isVisible || status().isFocusing) return
        lastTalk = SystemClock.elapsedRealtime()
        readOut(context.getString(R.string.calling, caller.name.ifEmpty { context.getString(R.string.somebody) }))
    }

    private fun takeCall(pickUp: Boolean) {
        val caller = caller ?: return say(context.getString(R.string.nobody_calls))
        voice.stop()
        if (!(if (pickUp) caller.pickUp() else caller.hangUp())) say(context.getString(R.string.cannot_call))
    }

    /** Aloud too, unless the pet is silent. The microphone waits meanwhile. */
    private fun readOut(text: String) {
        say(text)
        speakOver(text)
    }

    private fun speakOver(text: String) {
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
    fun startFocus(minutes: Int) = act { engine.startFocus(minutes) }
    fun endFocus() = act { engine.endFocus() }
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

    private fun applyOptions() {
        engine.setOptions(settings.paused, settings.stayWhereDropped)
        engine.setWater(settings.waterMinutes)
        placeHome()
        showWay()
    }

    private fun scheduleNext() = engine.status().let { scheduler.schedule(it.dueMillis, it.dueIsAlarm) }

    private fun openEngine() = try {
        Engine(character.manifest, character.sheet, file.read(), clock)
    } catch (e: IllegalArgumentException) {
        Log.e("Deskpet", "Starting fresh, the old memory is kept aside", e)
        file.setAside()
        Engine(character.manifest, character.sheet, "", clock)
    }

    private companion object {
        /** How advisor.txt begins what needs a look at the screen. */
        val STOP_WORDS = setOf("stop", "cancel", "ruko", "ruk", "रुको")
        const val STOPPING_MILLIS = 3_000L
        const val LOOKING = "on the screen:"
        val VOLUME = listOf(Touch.Key.VOLUME_UP, Touch.Key.VOLUME_DOWN, Touch.Key.MUTE, Touch.Key.UNMUTE).map(Touch::Press)
        const val BUSY_MILLIS = 2_000L
        /** After that long without talk, a sentence has to sound as if it was for the pet. */
        const val ATTENTION_MILLIS = 60_000L
        const val NEWS_MILLIS = 2_500L
        const val NEWS_AGAIN_MILLIS = 3_000L
        const val NEWS_AFTER_FOCUS_MILLIS = 15_000L
        const val CHIME_MILLIS = 1_500L
        const val MOST_NAMES = 3
        const val MOST_READ = 5
        const val LONGEST_NOTICE = 300
        const val MUSIC_MILLIS = 5_000L
        const val MUSIC_STARTS_MILLIS = 2_000L
        const val WEATHER_MILLIS = 30 * 60_000L
        const val WEATHER_AGAIN_MILLIS = 5 * 60_000L
        const val ANSWER_MILLIS = 60_000L
        const val MARKS_MILLIS = 30_000L
        const val LONGEST_SPEECH_MILLIS = 45_000L
    }
}
