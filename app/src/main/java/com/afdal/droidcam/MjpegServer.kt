package com.afdal.droidcam

import java.io.BufferedOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class MjpegServer(
    private val port: Int = 8080
) {
    private val running = AtomicBoolean(false)
    private val frameVersion = AtomicLong(0)
    private val clients = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var latestFrame: ByteArray? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return

        Thread {
            try {
                val socket = ServerSocket()
                serverSocket = socket
                socket.reuseAddress = true
                socket.bind(InetSocketAddress("0.0.0.0", port))

                while (running.get()) {
                    val client = socket.accept()
                    clients.execute { handleClient(client) }
                }
            } catch (e: Exception) {
                if (running.get()) stop()
            }
        }.start()
    }

    fun publishFrame(jpeg: ByteArray) {
        latestFrame = jpeg
        frameVersion.incrementAndGet()
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 10000
                val input = client.getInputStream()
                val request = ByteArray(2048)
                input.read(request)

                val output = BufferedOutputStream(client.getOutputStream())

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

                while (running.get() && !client.isClosed) {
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
                // Client disconnected.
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
    }

    fun isRunning(): Boolean = running.get()
}
