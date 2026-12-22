/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import java.net.URI
import java8.nio.channels.SeekableByteChannel
import java8.nio.file.AccessMode
import java8.nio.file.CopyOption
import java8.nio.file.DirectoryStream
import java8.nio.file.FileStore
import java8.nio.file.FileSystem
import java8.nio.file.LinkOption
import java8.nio.file.NoSuchFileException
import java8.nio.file.OpenOption
import java8.nio.file.Path
import java8.nio.file.WatchEvent
import java8.nio.file.WatchService
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileAttribute
import java8.nio.file.attribute.FileAttributeView
import java8.nio.file.attribute.FileTime
import java8.nio.file.attribute.UserPrincipalLookupService
import java8.nio.file.spi.FileSystemProvider
import me.zhanghai.android.files.provider.common.ByteString
import me.zhanghai.android.files.provider.common.ByteStringListPath
import me.zhanghai.android.files.provider.common.toByteString

/**
 * Paths on the real disk for plain JVM tests that only read attributes. The Linux provider needs Android's
 * native syscalls, so it can name paths but not look at files here.
 */
internal object JvmTestFileSystem : FileSystem() {
    private val provider = Provider()
    private val root = JvmTestPath(File.separator.toByteString())

    fun path(file: File): Path = getPath(file.path)

    override fun provider(): FileSystemProvider = provider
    override fun close() = Unit
    override fun isOpen(): Boolean = true
    override fun isReadOnly(): Boolean = false
    override fun getSeparator(): String = File.separator
    override fun getRootDirectories(): Iterable<Path> = listOf(root)
    override fun getFileStores(): Iterable<FileStore> = emptyList()
    override fun supportedFileAttributeViews(): Set<String> = setOf("basic")
    override fun getPath(first: String, vararg more: String): Path =
        JvmTestPath((listOf(first) + more).joinToString(File.separator).toByteString())
    override fun getPathMatcher(syntaxAndPattern: String) = throw UnsupportedOperationException()
    override fun getUserPrincipalLookupService(): UserPrincipalLookupService =
        throw UnsupportedOperationException()
    override fun newWatchService(): WatchService = throw UnsupportedOperationException()

    private class Provider : FileSystemProvider() {
        override fun getScheme(): String = "file"
        override fun newFileSystem(uri: URI, env: Map<String, *>): FileSystem = JvmTestFileSystem
        override fun getFileSystem(uri: URI): FileSystem = JvmTestFileSystem
        override fun getPath(uri: URI): Path = path(File(uri))

        override fun <A : BasicFileAttributes> readAttributes(
            path: Path,
            type: Class<A>,
            vararg options: LinkOption
        ): A {
            if (type != BasicFileAttributes::class.java) throw UnsupportedOperationException()
            val file = java.nio.file.Paths.get(path.toString())
            val nioOptions = if (LinkOption.NOFOLLOW_LINKS in options) {
                arrayOf(java.nio.file.LinkOption.NOFOLLOW_LINKS)
            } else {
                emptyArray()
            }
            val attributes = try {
                java.nio.file.Files.readAttributes(
                    file, java.nio.file.attribute.BasicFileAttributes::class.java, *nioOptions
                )
            } catch (e: java.nio.file.NoSuchFileException) {
                throw NoSuchFileException(path.toString())
            }
            @Suppress("UNCHECKED_CAST")
            return Attributes(attributes) as A
        }

        override fun checkAccess(path: Path, vararg modes: AccessMode) {
            readAttributes(path, BasicFileAttributes::class.java)
        }

        override fun newByteChannel(
            file: Path,
            options: Set<OpenOption>,
            vararg attributes: FileAttribute<*>
        ): SeekableByteChannel = throw UnsupportedOperationException()
        override fun newDirectoryStream(
            directory: Path,
            filter: DirectoryStream.Filter<in Path>
        ): DirectoryStream<Path> = throw UnsupportedOperationException()
        override fun createDirectory(directory: Path, vararg attributes: FileAttribute<*>) =
            throw UnsupportedOperationException()
        override fun delete(path: Path) = throw UnsupportedOperationException()
        override fun copy(source: Path, target: Path, vararg options: CopyOption) =
            throw UnsupportedOperationException()
        override fun move(source: Path, target: Path, vararg options: CopyOption) =
            throw UnsupportedOperationException()
        override fun isSameFile(path: Path, path2: Path): Boolean = throw UnsupportedOperationException()
        override fun isHidden(path: Path): Boolean = throw UnsupportedOperationException()
        override fun getFileStore(path: Path): FileStore = throw UnsupportedOperationException()
        override fun <V : FileAttributeView> getFileAttributeView(
            path: Path,
            type: Class<V>,
            vararg options: LinkOption
        ): V? = null
        override fun readAttributes(
            path: Path,
            attributes: String,
            vararg options: LinkOption
        ): Map<String, Any> = throw UnsupportedOperationException()
        override fun setAttribute(path: Path, attribute: String, value: Any, vararg options: LinkOption) =
            throw UnsupportedOperationException()
    }

    private class Attributes(
        private val attributes: java.nio.file.attribute.BasicFileAttributes
    ) : BasicFileAttributes {
        override fun lastModifiedTime(): FileTime = FileTime.fromMillis(attributes.lastModifiedTime().toMillis())
        override fun lastAccessTime(): FileTime = lastModifiedTime()
        override fun creationTime(): FileTime = lastModifiedTime()
        override fun isRegularFile(): Boolean = attributes.isRegularFile
        override fun isDirectory(): Boolean = attributes.isDirectory
        override fun isSymbolicLink(): Boolean = attributes.isSymbolicLink
        override fun isOther(): Boolean = attributes.isOther
        override fun size(): Long = attributes.size()
        override fun fileKey(): Any? = attributes.fileKey()
    }
}

internal class JvmTestPath : ByteStringListPath<JvmTestPath> {
    constructor(path: ByteString) : super(File.separatorChar.code.toByte(), path)

    private constructor(absolute: Boolean, segments: List<ByteString>) :
        super(File.separatorChar.code.toByte(), absolute, segments)

    override fun isPathAbsolute(path: ByteString): Boolean =
        path.isNotEmpty() && path[0] == File.separatorChar.code.toByte()
    override fun createPath(path: ByteString) = JvmTestPath(path)
    override fun createPath(absolute: Boolean, segments: List<ByteString>) = JvmTestPath(absolute, segments)
    override val defaultDirectory: JvmTestPath
        get() = JvmTestPath(File("").absolutePath.toByteString())
    override fun getFileSystem(): FileSystem = JvmTestFileSystem
    override fun getRoot(): JvmTestPath? = if (isAbsolute) JvmTestPath(File.separator.toByteString()) else null
    override fun toRealPath(vararg options: LinkOption): JvmTestPath =
        JvmTestPath(toFile().canonicalPath.toByteString())
    override fun toFile(): File = File(toString())
    override fun register(
        watcher: WatchService,
        events: Array<WatchEvent.Kind<*>>,
        vararg modifiers: WatchEvent.Modifier
    ) = throw UnsupportedOperationException()
}
