package com.afdal.droidcam

import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class MjpegServer(
    private val port: Int = 8080,
    private val accessToken: String
) {
    private val running = AtomicBoolean(false)
    private val frameVersion = AtomicLong(0)
    private val clients = Executors.newFixedThreadPool(2)
    private val permits = Semaphore(2)
    private val clientSockets = java.util.Collections.synchronizedSet(
        mutableSetOf<Socket>()
    )

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var latestFrame: ByteArray? = null

    fun start(onStarted: (Boolean, String?) -> Unit = { _, _ -> }) {
        if (!running.compareAndSet(false, true)) {
            onStarted(false, "Server sudah pernah dimulai.")
            return
        }

        Thread {
            try {
                val socket = ServerSocket()
                serverSocket = socket
                socket.reuseAddress = true
                socket.bind(InetSocketAddress("0.0.0.0", port))

                if (!running.get() || socket.isClosed) {
                    try {
                        socket.close()
                    } catch (_: Exception) {
                    }

                    if (serverSocket === socket) {
                        serverSocket = null
                    }

                    onStarted(false, "Server dihentikan sebelum siap.")
                    return@Thread
                }

                onStarted(true, null)

                while (running.get()) {
                    val client = socket.accept()

                    if (!permits.tryAcquire()) {
                        client.close()
                        continue
                    }

                    synchronized(clientSockets) {
                        if (!running.get()) {
                            try {
                                client.close()
                            } catch (_: Exception) {
                            }
                            permits.release()
                        } else {
                            clientSockets.add(client)

                            try {
                                clients.execute {
                                    try {
                                        handleClient(client)
                                    } finally {
                                        synchronized(clientSockets) {
                                            clientSockets.remove(client)
                                        }
                                        permits.release()
                                    }
                                }
                            } catch (_: java.util.concurrent.RejectedExecutionException) {
                                clientSockets.remove(client)
                                try {
                                    client.close()
                                } catch (_: Exception) {
                                }
                                permits.release()
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                val message = e.message ?: "Kesalahan server tidak diketahui."
                val wasRunning = running.get()
                stop()

                if (wasRunning) {
                    onStarted(false, message)
                }
            }
        }.apply {
            name = "DroidCam-MJPEG"
            isDaemon = true
            start()
        }
    }

    fun publishFrame(jpeg: ByteArray) {
        if (!running.get()) return
        latestFrame = jpeg
        frameVersion.incrementAndGet()
    }

    private fun respondUnauthorized(output: BufferedOutputStream) {
        output.write(
            ("HTTP/1.1 401 Unauthorized\r\n" +
             "Content-Length: 0\r\n" +
             "Connection: close\r\n\r\n").toByteArray()
        )
        output.flush()
    }

    private fun handleClient(client: Socket) {
        client.use { socket ->
            try {
                socket.soTimeout = 5000

                val reader = BufferedReader(
                    InputStreamReader(
                        socket.getInputStream(),
                        StandardCharsets.US_ASCII
                    )
                )

                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")

                if (parts.size != 3 || parts[0] != "GET") return

                val expected = "/?token=$accessToken"
                val supplied = parts[1]

                val valid = MessageDigest.isEqual(
                    supplied.toByteArray(StandardCharsets.UTF_8),
                    expected.toByteArray(StandardCharsets.UTF_8)
                )

                if (!valid) {
                    respondUnauthorized(
                        BufferedOutputStream(socket.getOutputStream())
                    )
                    return
                }

                while (true) {
                    val header = reader.readLine() ?: break
                    if (header.isEmpty()) break
                }

                val output = BufferedOutputStream(socket.getOutputStream())

                output.write(
                    ("HTTP/1.1 200 OK\r\n" +
                     "Cache-Control: no-cache, no-store\r\n" +
                     "Pragma: no-cache\r\n" +
                     "Connection: close\r\n" +
                     "Content-Type: multipart/x-mixed-replace; boundary=frame\r\n\r\n")
                        .toByteArray()
                )
                output.flush()

                var lastVersion = -1L

                while (running.get() && !socket.isClosed) {
                    val version = frameVersion.get()

                    if (version != lastVersion) {
                        val frame = latestFrame

                        if (frame != null) {
                            output.write("--frame\r\n".toByteArray())
                            output.write("Content-Type: image/jpeg\r\n".toByteArray())
                            output.write("Content-Length: ${frame.size}\r\n\r\n".toByteArray())
                            output.write(frame)
                            output.write("\r\n".toByteArray())
                            output.flush()

                            lastVersion = version
                        }
                    } else {
                        Thread.sleep(10)
                    }
                }
            } catch (_: Exception) {
                // Client disconnected or request timed out.
            }
        }
    }

    fun stop() {
        running.set(false)

        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }

        serverSocket = null

        synchronized(clientSockets) {
            clientSockets.forEach {
                try {
                    it.close()
                } catch (_: Exception) {
                }
            }
            clientSockets.clear()
        }

        clients.shutdownNow()
        latestFrame = null
    }

    fun isRunning(): Boolean = running.get()
}
