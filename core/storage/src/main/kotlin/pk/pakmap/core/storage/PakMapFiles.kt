package pk.pakmap.core.storage

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Finds PakMap's offline data. Each kind lives in a sub-folder of a "data root":
 *
 * ```
 * <root>/maps/pakistan.map
 * <root>/search/pakistan-search.db
 * <root>/routing/segments4/E70_N30.rd5 (one file per 5° tile)
 * ```
 *
 * Roots searched, in order:
 * 1. The app's own folder (Android/data/<app>/files) — sync downloads go here, no permission needed.
 * 2. "PakMap/" at the top of internal storage, an SD card or a USB stick — so the user can
 *    simply copy the PakMap folder from a PC.
 *
 * When several copies exist, the newest file wins.
 *
 * Names are matched ignoring upper/lower case: FAT32 USB sticks written by Windows store short
 * names like "pakistan.map" as "PAKISTAN.MAP" (a lowercase flag many head units ignore).
 */
class PakMapFiles(context: Context) {

    private val appContext = context.applicationContext

    enum class Kind(val folder: String, val extension: String) {
        MAP("maps", ".map"),
        SEARCH("search", ".db"),
        ROUTING("routing/segments4", ".rd5"),
    }

    /** The base map (any .map that isn't an overlay). */
    fun findMap(): File? =
        dirs(Kind.MAP).flatMap { files(it, Kind.MAP) }.filterNot { isOverlay(it) }.maxByOrNull { it.lastModified() }

    /**
     * Overlay maps drawn on top of the base map, e.g. `pakistan-buildings.map`
     * (building footprints OpenStreetMap is missing). Newest copy of each name wins.
     */
    fun findOverlayMaps(): List<File> =
        dirs(Kind.MAP).flatMap { files(it, Kind.MAP) }.filter { isOverlay(it) }
            .groupBy { it.name }.values.map { copies -> copies.maxByOrNull { it.lastModified() }!! }

    private fun isOverlay(f: File) = f.name.endsWith(OVERLAY_SUFFIX, ignoreCase = true)

    fun findSearchDb(): File? = newestFile(Kind.SEARCH)

    /** Folder holding the most routing tiles (BRouter needs them together in one folder). */
    fun findRoutingDir(): File? = dirs(Kind.ROUTING)
        .map { it to files(it, Kind.ROUTING).size }
        .filter { it.second > 0 }
        .maxByOrNull { it.second }
        ?.first

    /** App-owned folder for [kind]; always writable. */
    fun appDir(kind: Kind): File =
        File(appRoot(), kind.folder).apply { mkdirs() }

    private fun newestFile(kind: Kind): File? =
        dirs(kind).flatMap { files(it, kind) }.maxByOrNull { it.lastModified() }

    private fun files(dir: File, kind: Kind): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(kind.extension, ignoreCase = true) && f.canRead() && f.length() > 0 }
            .orEmpty().asList()

    private fun dirs(kind: Kind): List<File> = roots().mapNotNull { child(it, kind.folder) }

    /** [path] ("routing/segments4") under [parent], each part matched ignoring case. */
    private fun child(parent: File, path: String): File? =
        path.split('/').fold(parent as File?) { dir, part ->
            dir?.listFiles { f -> f.isDirectory && f.name.equals(part, ignoreCase = true) }?.firstOrNull()
        }

    private fun appRoot(): File = appContext.getExternalFilesDir(null) ?: appContext.filesDir

    private fun roots(): List<File> {
        val roots = linkedSetOf(appRoot())
        // Root of each storage volume (internal, SD, USB) derived from the app's per-volume folder.
        appContext.getExternalFilesDirs(null).filterNotNull().forEach { appDir ->
            val volume = appDir.absolutePath.substringBefore("/Android/data/", missingDelimiterValue = "")
            if (volume.isNotEmpty()) child(File(volume), USER_FOLDER)?.let { roots += it }
        }
        @Suppress("DEPRECATION")
        child(Environment.getExternalStorageDirectory(), USER_FOLDER)?.let { roots += it }
        // Many head units mount USB sticks / SD cards outside Android's volume list, e.g.
        // /storage/udisk, /storage/udiskh1 (Faurecia-Coagent), /mnt/usbhost1, /mnt/extsd.
        mountedVolumes().forEach { vol -> child(vol, USER_FOLDER)?.let { roots += it } }
        return roots.toList()
    }

    /**
     * Folders where removable drives appear, including vendor paths Android doesn't report.
     * Writable ones (the app may only have read access) are listed by [writableUserFolders].
     */
    fun mountedVolumes(): List<File> =
        VOLUME_PARENTS.flatMap { parent ->
            File(parent).listFiles { f -> f.isDirectory && f.name !in IGNORED_VOLUMES && f.canRead() }
                ?.toList().orEmpty()
        }.distinctBy { it.absolutePath }

    /**
     * Where to save files the driver should find (reports, scans): a PakMap folder on a USB
     * stick/SD card if the app may write there, else "PakMap" on internal storage, else the
     * app's own folder. First entry is the preferred one.
     */
    fun writableUserFolders(): List<File> {
        val candidates = mountedVolumes().map { File(it, USER_FOLDER) } +
            @Suppress("DEPRECATION") File(Environment.getExternalStorageDirectory(), USER_FOLDER)
        return candidates.filter { dir -> (dir.isDirectory || dir.mkdirs()) && canReallyWrite(dir) } + appRoot()
    }

    /** True if [dir] is on a removable drive (USB stick / SD card), not internal storage. */
    fun isRemovable(dir: File): Boolean = mountedVolumes().any { dir.absolutePath.startsWith(it.absolutePath + "/") }

    /**
     * canWrite() lies on some head-unit mounts (FUSE views): create and delete a probe file.
     */
    private fun canReallyWrite(dir: File): Boolean = runCatching {
        val probe = File(dir, ".pakmap-write-test")
        probe.writeText("ok")
        probe.delete()
    }.getOrDefault(false)

    companion object {
        /** Folder name users create on a USB stick / SD card. */
        const val USER_FOLDER = "PakMap"

        /** Overlay map files end with this, e.g. pakistan-buildings.map. */
        const val OVERLAY_SUFFIX = "-buildings.map"

        private val VOLUME_PARENTS = listOf("/storage", "/mnt", "/mnt/media_rw")
        private val IGNORED_VOLUMES = setOf("emulated", "self", "sdcard0", "runtime", "secure", "asec", "obb", "user", "shell", "media_rw")
    }
}
