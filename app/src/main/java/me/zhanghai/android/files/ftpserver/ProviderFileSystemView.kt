/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ftpserver

import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.linux.isLinuxPath
import org.apache.ftpserver.ftplet.FileSystemView
import org.apache.ftpserver.ftplet.User
import java.io.File
import java.net.URI

class ProviderFileSystemView(private val user: User) : FileSystemView {
    private val homeDirectory: ProviderFtpFile
    private var workingDirectory: ProviderFtpFile

    init {
        val homeDirectoryPath = Paths.get(URI.create(user.homeDirectory))
        homeDirectory = ProviderFtpFile(
            homeDirectoryPath, homeDirectoryPath.relativize(homeDirectoryPath), user
        )
        workingDirectory = homeDirectory
    }

    override fun getHomeDirectory(): ProviderFtpFile = homeDirectory

    override fun getWorkingDirectory(): ProviderFtpFile = workingDirectory

    override fun changeWorkingDirectory(directoryString: String): Boolean {
        val directory = getFile(directoryString)
        if (!directory.isDirectory) {
            return false
        }
        workingDirectory = directory
        return true
    }

    override fun getFile(fileString: String): ProviderFtpFile {
        val isAbsolute = fileString.startsWith("/")
        val homeDirectoryPath = homeDirectory.physicalFile
        val parentPath = if (isAbsolute) homeDirectoryPath else workingDirectory.physicalFile
        val relativeFileString = if (isAbsolute) fileString.drop(1) else fileString
        val filePath = parentPath.resolve(relativeFileString).normalize()
        if (!filePath.startsWith(homeDirectoryPath) || filePath.leavesThroughLink(homeDirectoryPath)) {
            return homeDirectory
        }
        return ProviderFtpFile(filePath, homeDirectoryPath.relativize(filePath), user)
    }

    /** A link inside the home folder must not give clients a way out of it. */
    private fun Path.leavesThroughLink(home: Path): Boolean {
        if (this == home || !isLinuxPath) {
            return false
        }
        val file = File(toString())
        // canonicalPath leaves a dangling link as it is, yet writing to it would create its target: a
        // name that is listed but does not exist is such a link.
        if (!file.exists() && file.parentFile?.list()?.contains(file.name) == true) {
            return true
        }
        val homeReal = File(home.toString()).canonicalPath
        val real = file.canonicalPath
        return real != homeReal && !real.startsWith("$homeReal/")
    }

    override fun isRandomAccessible(): Boolean =
        // TODO: Better way of determining if the provider is random accessible.
        !homeDirectory.physicalFile.isArchivePath

    override fun dispose() {}
}
