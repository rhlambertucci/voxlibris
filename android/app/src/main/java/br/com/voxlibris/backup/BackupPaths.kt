package br.com.voxlibris.backup

internal object BackupPaths {
    val DOCUMENT = Regex("documents/[a-f0-9]{64}\\.(epub|pdf)")
}
