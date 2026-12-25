package io.github.asterlywin.navora

import java.io.File

/**
 * Where render-preview tests write their PNG.
 *
 * CI root cause (W4/W5/W6 red, local green): the tests wrote to the
 * absolute developer path /home/hatch/workspace/your_files/... On a CI
 * runner that directory does not exist and cannot be created
 * (mkdirs() fails silently), so FileOutputStream threw
 * FileNotFoundException and the whole test job went red while every
 * local run passed. Previews now go to NAVORA_PREVIEW_DIR when set,
 * else the module build dir — writable everywhere.
 */
fun previewFile(name: String): File {
    val dir = System.getenv("NAVORA_PREVIEW_DIR")?.takeIf { it.isNotBlank() }
        ?: "build/previews"
    return File(dir, name).also { it.parentFile?.mkdirs() }
}
