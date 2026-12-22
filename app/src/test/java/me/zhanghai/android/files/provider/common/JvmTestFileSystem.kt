/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.provider.common

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URI
import java.nio.ByteBuffer
import java.nio.file.Files as HostFiles
import java.nio.file.LinkOption as HostLinkOption
import java.nio.file.StandardCopyOption as HostCopyOption
import java.nio.file.attribute.BasicFileAttributes as HostBasicFileAttributes
import java.nio.file.attribute.FileTime as HostFileTime
import java8.nio.channels.SeekableByteChannel
import java8.nio.file.AccessDeniedException
import java8.nio.file.AccessMode
import java8.nio.file.CopyOption
import java8.nio.file.DirectoryNotEmptyException
import java8.nio.file.DirectoryStream
import java8.nio.file.FileAlreadyExistsException
import java8.nio.file.FileStore
import java8.nio.file.FileSystem
import java8.nio.file.LinkOption
import java8.nio.file.NoSuchFileException
import java8.nio.file.NotDirectoryException
import java8.nio.file.OpenOption
import java8.nio.file.Path
import java8.nio.file.StandardCopyOption
import java8.nio.file.StandardOpenOption
import java8.nio.file.WatchEvent
import java8.nio.file.WatchKey
import java8.nio.file.WatchService
import java8.nio.file.attribute.BasicFileAttributeView
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileAttribute
import java8.nio.file.attribute.FileAttributeView
import java8.nio.file.attribute.FileTime
import java8.nio.file.attribute.UserPrincipalLookupService
import java8.nio.file.spi.FileSystemProvider

internal object JvmTestFileSystems {
    private val fileSystem = JvmTestFileSystem(JvmTestFileSystemProvider())

    init {
        fileSystem.testProvider.fileSystem = fileSystem
    }

    fun path(file: File): Path = fileSystem.getPath(file.absolutePath)

    fun path(path: String): Path = fileSystem.getPath(path)

    fun newFileSystem(): JvmTestFileSystem =
        JvmTestFileSystem(JvmTestFileSystemProvider()).also { it.testProvider.fileSystem = it }
}

internal class JvmTestFileSystemProvider : FileSystemProvider() {
    internal lateinit var fileSystem: JvmTestFileSystem

    /** Makes closing a written file fail, as a network upload reports a failure on close. */
    internal var failCloseAfterWrite = false

    override fun getScheme(): String = "jvmtest"

    override fun newFileSystem(uri: URI, env: Map<String, *>): FileSystem = fileSystem

    override fun getFileSystem(uri: URI): FileSystem = fileSystem

    override fun getPath(uri: URI): Path = fileSystem.getPath(uri.path)

    override fun newByteChannel(
        path: Path,
        options: Set<OpenOption>,
        vararg attributes: FileAttribute<*>
    ): SeekableByteChannel = mapped {
        val file = path.hostFile()
        val parsed = options.toOpenOptions()
        if (parsed.createNew && file.exists()) throw java.nio.file.FileAlreadyExistsException(file.path)
        if (!file.exists()) {
            if (!parsed.create && !parsed.createNew) throw java.nio.file.NoSuchFileException(file.path)
            file.parentFile?.let {
                if (!it.isDirectory) throw java.nio.file.NoSuchFileException(it.path)
            }
            file.createNewFile()
        }
        val randomAccessFile = RandomAccessFile(file, if (parsed.write) "rw" else "r")
        if (parsed.truncateExisting && parsed.write) randomAccessFile.setLength(0)
        if (parsed.append) randomAccessFile.seek(randomAccessFile.length())
        JvmTestSeekableByteChannel(
            randomAccessFile, parsed.append, parsed.deleteOnClose, file,
            failCloseAfterWrite && parsed.write
        )
    }

    override fun newDirectoryStream(
        directory: Path,
        filter: DirectoryStream.Filter<in Path>
    ): DirectoryStream<Path> = mapped {
        val file = directory.hostFile()
        if (!file.exists()) throw java.nio.file.NoSuchFileException(file.path)
        val children = file.listFiles() ?: throw java.nio.file.NotDirectoryException(file.path)
        PathListDirectoryStream(children.map { fileSystem.getPath(it.absolutePath) }, filter)
    }

    override fun createDirectory(directory: Path, vararg attributes: FileAttribute<*>) {
        mapped {
            val file = directory.hostFile()
            if (file.exists()) throw java.nio.file.FileAlreadyExistsException(file.path)
            if (file.parentFile?.isDirectory != true) throw java.nio.file.NoSuchFileException(file.path)
            if (!file.mkdir()) throw IOException(file.path)
        }
    }

    override fun delete(path: Path) {
        mapped { HostFiles.delete(path.hostFile().toPath()) }
    }

    override fun copy(source: Path, target: Path, vararg options: CopyOption) {
        mapped {
            val hostOptions = options.mapNotNull<CopyOption, java.nio.file.CopyOption> {
                when (it) {
                    StandardCopyOption.REPLACE_EXISTING -> HostCopyOption.REPLACE_EXISTING
                    StandardCopyOption.COPY_ATTRIBUTES -> HostCopyOption.COPY_ATTRIBUTES
                    LinkOption.NOFOLLOW_LINKS -> HostLinkOption.NOFOLLOW_LINKS
                    else -> null
                }
            }.toTypedArray()
            HostFiles.copy(source.hostFile().toPath(), target.hostFile().toPath(), *hostOptions)
        }
    }

    override fun move(source: Path, target: Path, vararg options: CopyOption) {
        mapped {
            val hostOptions = options.mapNotNull<CopyOption, java.nio.file.CopyOption> {
                when (it) {
                    StandardCopyOption.REPLACE_EXISTING -> HostCopyOption.REPLACE_EXISTING
                    StandardCopyOption.ATOMIC_MOVE -> HostCopyOption.ATOMIC_MOVE
                    else -> null
                }
            }.toTypedArray()
            HostFiles.move(source.hostFile().toPath(), target.hostFile().toPath(), *hostOptions)
        }
    }

    override fun isSameFile(path: Path, path2: Path): Boolean = mapped {
        HostFiles.isSameFile(path.hostFile().toPath(), path2.hostFile().toPath())
    }

    override fun isHidden(path: Path): Boolean = mapped { HostFiles.isHidden(path.hostFile().toPath()) }

    override fun getFileStore(path: Path): FileStore = throw UnsupportedOperationException()

    override fun checkAccess(path: Path, vararg modes: AccessMode) {
        val file = path.hostFile()
        if (!file.exists()) throw NoSuchFileException(file.path)
        val allowed = modes.all {
            when (it) {
                AccessMode.READ -> file.canRead()
                AccessMode.WRITE -> file.canWrite()
                AccessMode.EXECUTE -> file.canExecute()
            }
        }
        if (!allowed) throw AccessDeniedException(file.path)
    }

    override fun <V : FileAttributeView> getFileAttributeView(
        path: Path,
        type: Class<V>,
        vararg options: LinkOption
    ): V? {
        if (type != BasicFileAttributeView::class.java) return null
        @Suppress("UNCHECKED_CAST")
        return JvmTestBasicFileAttributeView(path, options) as V
    }

    override fun <A : BasicFileAttributes> readAttributes(
        path: Path,
        type: Class<A>,
        vararg options: LinkOption
    ): A {
        if (type != BasicFileAttributes::class.java) throw UnsupportedOperationException(type.name)
        val hostOptions = options.hostLinkOptions()
        val attributes = mapped {
            HostFiles.readAttributes(path.hostFile().toPath(), HostBasicFileAttributes::class.java, *hostOptions)
        }
        @Suppress("UNCHECKED_CAST")
        return JvmTestBasicFileAttributes(attributes) as A
    }

    override fun readAttributes(
        path: Path,
        attributes: String,
        vararg options: LinkOption
    ): Map<String, Any> = throw UnsupportedOperationException(attributes)

    override fun setAttribute(path: Path, attribute: String, value: Any, vararg options: LinkOption) {
        if (attribute != "basic:lastModifiedTime") throw UnsupportedOperationException(attribute)
        getFileAttributeView(path, BasicFileAttributeView::class.java, *options)!!
            .setTimes(value as FileTime, null, null)
    }

    override fun createSymbolicLink(link: Path, target: Path, vararg attributes: FileAttribute<*>) {
        val targetText = (target as? ByteStringPath)?.toByteString()?.toString() ?: target.toString()
        mapped { HostFiles.createSymbolicLink(link.hostFile().toPath(), java.nio.file.Paths.get(targetText)) }
    }

    override fun readSymbolicLink(link: Path): Path = mapped {
        val target = HostFiles.readSymbolicLink(link.hostFile().toPath()).toString()
        ByteStringPath(target.toByteString())
    }

    private fun Path.hostFile(): File = (this as JvmTestPath).toFile()

    private fun Array<out LinkOption>.hostLinkOptions(): Array<HostLinkOption> =
        if (contains(LinkOption.NOFOLLOW_LINKS)) arrayOf(HostLinkOption.NOFOLLOW_LINKS) else emptyArray()

    private inline fun <T> mapped(block: () -> T): T = try {
        block()
    } catch (exception: java.nio.file.NoSuchFileException) {
        throw NoSuchFileException(exception.file, exception.otherFile, exception.reason)
    } catch (exception: java.nio.file.FileAlreadyExistsException) {
        throw FileAlreadyExistsException(exception.file, exception.otherFile, exception.reason)
    } catch (exception: java.nio.file.DirectoryNotEmptyException) {
        throw DirectoryNotEmptyException(exception.file)
    } catch (exception: java.nio.file.AccessDeniedException) {
        throw AccessDeniedException(exception.file, exception.otherFile, exception.reason)
    } catch (exception: java.nio.file.NotDirectoryException) {
        throw NotDirectoryException(exception.file)
    }
}

internal class JvmTestFileSystem(internal val testProvider: JvmTestFileSystemProvider) : FileSystem() {
    internal val rootDirectory = JvmTestPath(this, File.separator.toByteString())

    override fun provider(): FileSystemProvider = testProvider
    override fun close() = Unit
    override fun isOpen(): Boolean = true
    override fun isReadOnly(): Boolean = false
    override fun getSeparator(): String = File.separator
    override fun getRootDirectories(): Iterable<Path> = listOf(rootDirectory)
    override fun getFileStores(): Iterable<FileStore> = emptyList()
    override fun supportedFileAttributeViews(): Set<String> = setOf("basic")
    override fun getPath(first: String, vararg more: String): JvmTestPath =
        JvmTestPath(this, (listOf(first) + more).joinToString(separator).toByteString())
    override fun getPathMatcher(syntaxAndPattern: String) = throw UnsupportedOperationException()
    override fun getUserPrincipalLookupService(): UserPrincipalLookupService =
        throw UnsupportedOperationException()
    override fun newWatchService(): WatchService = throw UnsupportedOperationException()
}

internal class JvmTestPath : ByteStringListPath<JvmTestPath> {
    private val testFileSystem: JvmTestFileSystem

    constructor(fileSystem: JvmTestFileSystem, path: ByteString) :
        super(File.separatorChar.code.toByte(), path) {
        testFileSystem = fileSystem
    }

    private constructor(
        fileSystem: JvmTestFileSystem,
        absolute: Boolean,
        segments: List<ByteString>
    ) : super(File.separatorChar.code.toByte(), absolute, segments) {
        testFileSystem = fileSystem
    }

    override fun isPathAbsolute(path: ByteString): Boolean =
        path.isNotEmpty() && path[0] == File.separatorChar.code.toByte()
    override fun createPath(path: ByteString) = JvmTestPath(testFileSystem, path)
    override fun createPath(absolute: Boolean, segments: List<ByteString>) =
        JvmTestPath(testFileSystem, absolute, segments)
    override val defaultDirectory: JvmTestPath
        get() = JvmTestPath(testFileSystem, File("").absolutePath.toByteString())
    override fun getFileSystem(): JvmTestFileSystem = testFileSystem
    override fun getRoot(): JvmTestPath? = if (isAbsolute) testFileSystem.rootDirectory else null
    override fun toRealPath(vararg options: LinkOption): JvmTestPath =
        JvmTestPath(testFileSystem, toFile().canonicalPath.toByteString())
    override fun toFile(): File = File(toString())
    override fun register(
        watcher: WatchService,
        events: Array<WatchEvent.Kind<*>>,
        vararg modifiers: WatchEvent.Modifier
    ): WatchKey = throw UnsupportedOperationException()
}

private class JvmTestSeekableByteChannel(
    private val file: RandomAccessFile,
    private val append: Boolean,
    private val deleteOnClose: Boolean,
    private val hostFile: File,
    private val failClose: Boolean = false
) : SeekableByteChannel, ForceableChannel {
    private var open = true
    override fun read(dst: ByteBuffer): Int = file.channel.read(dst)
    override fun write(src: ByteBuffer): Int {
        if (append) file.seek(file.length())
        return file.channel.write(src)
    }
    override fun position(): Long = file.filePointer
    override fun position(newPosition: Long): SeekableByteChannel = apply { file.seek(newPosition) }
    override fun size(): Long = file.length()
    override fun truncate(size: Long): SeekableByteChannel = apply { file.setLength(size) }
    override fun force(metaData: Boolean) = file.channel.force(metaData)
    override fun isOpen(): Boolean = open
    override fun close() {
        if (!open) return
        open = false
        file.close()
        if (deleteOnClose) hostFile.delete()
        if (failClose) throw IOException("Upload rejected on close")
    }
}

private class JvmTestBasicFileAttributes(
    private val attributes: HostBasicFileAttributes
) : BasicFileAttributes {
    override fun lastModifiedTime(): FileTime = attributes.lastModifiedTime().toBackport()
    override fun lastAccessTime(): FileTime = attributes.lastAccessTime().toBackport()
    override fun creationTime(): FileTime = attributes.creationTime().toBackport()
    override fun isRegularFile(): Boolean = attributes.isRegularFile
    override fun isDirectory(): Boolean = attributes.isDirectory
    override fun isSymbolicLink(): Boolean = attributes.isSymbolicLink
    override fun isOther(): Boolean = attributes.isOther
    override fun size(): Long = attributes.size()
    override fun fileKey(): Any? = attributes.fileKey()
}

private class JvmTestBasicFileAttributeView(
    private val path: Path,
    private val options: Array<out LinkOption>
) : BasicFileAttributeView {
    override fun name(): String = "basic"
    override fun readAttributes(): BasicFileAttributes =
        path.fileSystem.provider().readAttributes(path, BasicFileAttributes::class.java, *options)
    override fun setTimes(lastModifiedTime: FileTime?, lastAccessTime: FileTime?, createTime: FileTime?) {
        val view = HostFiles.getFileAttributeView(
            File(path.toString()).toPath(), java.nio.file.attribute.BasicFileAttributeView::class.java,
            *if (options.contains(LinkOption.NOFOLLOW_LINKS)) arrayOf(HostLinkOption.NOFOLLOW_LINKS) else emptyArray()
        )
        view.setTimes(
            lastModifiedTime?.let { HostFileTime.fromMillis(it.toMillis()) },
            lastAccessTime?.let { HostFileTime.fromMillis(it.toMillis()) },
            createTime?.let { HostFileTime.fromMillis(it.toMillis()) }
        )
    }
}

private fun HostFileTime.toBackport(): FileTime = FileTime.fromMillis(toMillis())
