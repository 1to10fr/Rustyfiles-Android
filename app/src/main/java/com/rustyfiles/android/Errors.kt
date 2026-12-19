package com.rustyfiles.android

import uniffi.rf_android.ArchiveException
import uniffi.rf_android.FsException

object Errors {
    fun describe(e: Throwable): String = when (e) {
        is FsException.NotFound -> "Not found: ${e.path}"
        is FsException.PermissionDenied -> "No permission: ${e.path}"
        is FsException.Other -> "${e.path}: ${e.detail}"
        is ArchiveException.PasswordNeeded -> "This archive needs a password"
        is ArchiveException.Failed -> e.detail
        else -> e.message ?: e.javaClass.simpleName
    }
}
