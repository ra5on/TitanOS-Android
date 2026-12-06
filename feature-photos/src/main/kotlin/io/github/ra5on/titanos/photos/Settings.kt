package io.github.ra5on.titanos.photos

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.ra5on.titanos.net.NasNames
import io.github.ra5on.titanos.net.NasRegistry

/** Einstellungen der Foto-Sicherung (Entwurf 31). Ab Werk aus, bis man sie einschaltet. */
data class PhotoSettings(
    val enabled: Boolean = false,
    /** Freigabe, z. B. `share/Fotos`, und ihr Name für die Anzeige. */
    val root: String = "",
    val rootName: String = "",
    /** Ordner in der Freigabe, z. B. „Handy Zeus“. */
    val dir: String = "",
    /** Gewählte Ordner am Handy (RELATIVE_PATH); null: die Kamera (DCIM/…). */
    val folders: Set<String>? = null,
    /** 1.08: wann je Art (WLAN, mobile Daten, nur beim Laden). */
    val photoCond: Conditions = Conditions(),
    val videoCond: Conditions = Conditions(charging = true),
    /** 1.08: Roaming, Akku, Energiesparen, Zeitfenster, mobile Daten. */
    val limits: Limits = Limits(),
    /** Doppelte am Inhalt erkennen (SHA-256), auch nach Umbenennen. */
    val skipDuplicates: Boolean = true,
    /** Ordnerstruktur, Monatsformat und Dateiname. */
    val layout: LayoutChoice = LayoutChoice(),
    /** Bei gleichem Namen mit anderem Inhalt. */
    val sameName: SameName = SameName.Rename,
    /** Videos in ein eigenes Ziel. */
    val videoOwnTarget: Boolean = false,
    val videoRoot: String = "",
    val videoRootName: String = "",
    val videoDir: String = "",
    /** Welche Aufnahmen: Bewegtbilder, Screenshots, RAW, ab wann. */
    val include: Include = Include(),
    /** Fotos und Videos überhaupt sichern (je Art abschaltbar). */
    val photosOn: Boolean = true,
    val videosOn: Boolean = true,
) {
    /** Früher gab es nur den Schalter „Jahr/Monat“; er entspricht diesen Strukturen. */
    val yearMonth: Boolean get() = layout.structure == Structure.YearMonth

    private val videoSeparate: Boolean get() = videoOwnTarget && videoRoot.isNotEmpty()

    /**
     * Ohne gewähltes Video-Ziel gehen Videos weiter ins Ziel der Fotos; die Sicherung hält nicht an.
     * Seit 1.09 darf [dir] leer sein: direkt in die Freigabe (bis 1.08 war es nie leer, wenn [root] gesetzt war).
     */
    val hasTarget: Boolean get() = root.isNotEmpty()

    /** Kennung des Ziels; was für ein anderes Ziel gesichert wurde, gilt hier nicht. Format wie bisher. */
    val target: String get() = "$root/${dir.trim('/')}"

    /** „Patrick › Fotos › Pixel“ bzw. nur „Patrick“, wenn die Aufnahmen direkt in die Freigabe gehen. */
    fun placeOf(kind: Kind): String =
        listOf(rootNameOf(kind).ifEmpty { rootOf(kind).substringAfter('/') }, dirOf(kind)).filter { it.isNotEmpty() }.joinToString(" › ") { it.replace("/", " › ") }

    fun rootOf(kind: Kind): String = if (kind == Kind.Video && videoSeparate) videoRoot else root
    fun rootNameOf(kind: Kind): String = if (kind == Kind.Video && videoSeparate) videoRootName else rootName
    fun dirOf(kind: Kind): String = (if (kind == Kind.Video && videoSeparate) videoDir else dir).trim('/')

    /** Ziel je Art im selben Format wie [target], damit alte Marken weiter passen. */
    fun targetOf(kind: Kind): String = "${rootOf(kind)}/${dirOf(kind)}"

    fun condOf(kind: Kind): Conditions = if (kind == Kind.Photo) photoCond else videoCond

    fun withCond(kind: Kind, c: Conditions): PhotoSettings = if (kind == Kind.Photo) copy(photoCond = c) else copy(videoCond = c)

    /** Die Stufe bis 1.07 (Anzeige und ältere Fassungen). */
    fun whenOf(kind: Kind): When = condOf(kind).legacy()

    val photos: When get() = photoCond.legacy()
    val videos: When get() = videoCond.legacy()

    /** Darf irgendeine Art über mobile Daten („Jetzt sichern“ und ältere Fassungen). */
    val mobileData: Boolean get() = photoCond.mobile || videoCond.mobile

    /** Welche Arten gerade gesichert werden. */
    fun kindsOn(): Set<Kind> = buildSet {
        if (photosOn) add(Kind.Photo)
        if (videosOn) add(Kind.Video)
    }
}

/**
 * Hält die Einstellungen in den SharedPreferences der App (nur auf dem Handy),
 * je NAS eigene ([nas], Einstellungen `photos` bzw. `photos-<nas>`).
 */
class SettingsStore(context: Context, nas: String = NasRegistry.LEGACY_ID) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("photos" + NasNames.suffix(nas), Context.MODE_PRIVATE)

    fun load(): PhotoSettings = read(
        { k, d -> prefs.getBoolean(k, d) },
        { k -> prefs.getString(k, null) },
        { k -> prefs.getLong(k, 0L) },
        { if (prefs.contains("folders")) prefs.getStringSet("folders", emptySet())!!.toSet() else null },
        { k, d -> prefs.getInt(k, d) },
        { k -> prefs.contains(k) },
    )

    fun save(s: PhotoSettings) = prefs.edit {
        putBoolean("enabled", s.enabled)
        putString("root", s.root)
        putString("rootName", s.rootName)
        putString("dir", s.dir)
        // Den alten Schalter weiter schreiben, falls eine ältere Fassung der App die Daten liest.
        putBoolean("yearMonth", s.layout.structure != Structure.Flat)
        if (s.folders == null) remove("folders") else putStringSet("folders", s.folders)
        // Die Stufen bis 1.07 weiter schreiben, falls eine ältere Fassung der App die Daten liest.
        putString("photos", s.photos.name)
        putString("videos", s.videos.name)
        putBoolean("mobileData", s.mobileData)
        putBoolean("photoWifi", s.photoCond.wifi)
        putBoolean("photoMobile", s.photoCond.mobile)
        putBoolean("photoCharging", s.photoCond.charging)
        putBoolean("videoWifi", s.videoCond.wifi)
        putBoolean("videoMobile", s.videoCond.mobile)
        putBoolean("videoCharging", s.videoCond.charging)
        putBoolean("roaming", s.limits.roaming)
        putInt("minBattery", s.limits.minBattery)
        putBoolean("notPowerSave", s.limits.notPowerSave)
        putInt("windowFrom", s.limits.windowFrom)
        putInt("windowTo", s.limits.windowTo)
        putInt("mobileMaxMb", s.limits.mobileMaxMb)
        putInt("mobileMonthMb", s.limits.mobileMonthMb)
        putBoolean("skipDuplicates", s.skipDuplicates)
        putString("structure", s.layout.structure.name)
        putString("pattern", s.layout.pattern)
        putString("monthFormat", s.layout.month.name)
        putString("naming", s.layout.naming.name)
        putString("namePattern", s.layout.namePattern)
        putString("sameName", s.sameName.name)
        putBoolean("videoOwnTarget", s.videoOwnTarget)
        putString("videoRoot", s.videoRoot)
        putString("videoRootName", s.videoRootName)
        putString("videoDir", s.videoDir)
        putBoolean("motion", s.include.motion)
        putBoolean("screenshots", s.include.screenshots)
        putBoolean("raw", s.include.raw)
        putLong("sinceMs", s.include.sinceMs)
        putBoolean("photosOn", s.photosOn)
        putBoolean("videosOn", s.videosOn)
    }

    fun clear() = prefs.edit { clear() }

    companion object {
        private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E = enumValues<E>().firstOrNull { it.name == name } ?: fallback

        /**
         * Liest die Einstellungen; ohne die neuen Schlüssel (Update von 0.03)
         * wird aus „Jahr/Monat an“ die Struktur Jahr/Monat, aus „aus“ ein Ordner.
         */
        fun read(
            bool: (String, Boolean) -> Boolean,
            str: (String) -> String?,
            long: (String) -> Long,
            folders: () -> Set<String>?,
            int: (String, Int) -> Int = { _, d -> d },
            has: (String) -> Boolean = { false },
        ): PhotoSettings {
            val legacy = if (bool("yearMonth", true)) Structure.YearMonth else Structure.Flat
            val defaults = LayoutChoice()
            // Bis 1.07 gab es Stufen und einen gemeinsamen Schalter für mobile Daten; daraus werden die Schalter.
            val oldMobile = bool("mobileData", false)
            fun cond(prefix: String, key: String, fallback: When): Conditions =
                if (has(prefix + "Wifi")) {
                    Conditions(bool(prefix + "Wifi", true), bool(prefix + "Mobile", false), bool(prefix + "Charging", false))
                } else {
                    Conditions.from(enumOr(str(key), fallback), oldMobile)
                }
            return PhotoSettings(
                enabled = bool("enabled", false),
                root = str("root").orEmpty(),
                rootName = str("rootName").orEmpty(),
                dir = str("dir").orEmpty(),
                folders = folders(),
                photoCond = cond("photo", "photos", When.Wifi),
                videoCond = cond("video", "videos", When.WifiCharging),
                limits = Limits(
                    roaming = bool("roaming", false),
                    minBattery = int("minBattery", 0).coerceIn(0, 95),
                    notPowerSave = bool("notPowerSave", false),
                    windowFrom = int("windowFrom", -1).coerceIn(-1, 23),
                    windowTo = int("windowTo", -1).coerceIn(-1, 23),
                    mobileMaxMb = int("mobileMaxMb", 0).coerceAtLeast(0),
                    mobileMonthMb = int("mobileMonthMb", 0).coerceAtLeast(0),
                ),
                skipDuplicates = bool("skipDuplicates", true),
                layout = LayoutChoice(
                    structure = enumOr(str("structure"), legacy),
                    pattern = str("pattern") ?: defaults.pattern,
                    month = enumOr(str("monthFormat"), MonthFormat.Number),
                    naming = enumOr(str("naming"), Naming.Original),
                    namePattern = str("namePattern") ?: defaults.namePattern,
                ),
                sameName = enumOr(str("sameName"), SameName.Rename),
                videoOwnTarget = bool("videoOwnTarget", false),
                videoRoot = str("videoRoot").orEmpty(),
                videoRootName = str("videoRootName").orEmpty(),
                videoDir = str("videoDir").orEmpty(),
                include = Include(
                    motion = bool("motion", true),
                    screenshots = bool("screenshots", true),
                    raw = bool("raw", true),
                    sinceMs = long("sinceMs"),
                ),
                photosOn = bool("photosOn", true),
                videosOn = bool("videosOn", true),
            )
        }
    }
}
