package com.example.myapplication

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class TCPServerService : Service() {

    private lateinit var serverSocket: ServerSocket
    private val executorService: ExecutorService = Executors.newCachedThreadPool()
    private val clientHandlers = mutableListOf<ClientHandler>()
    private var isRunning = false
    private val SERVER_PORT = 8910 // Asigurați-vă că acest port se potrivește cu cel din MainActivity

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("TCPServerService", "Service is starting...")
        startServer()
        return START_NOT_STICKY
    }

    private fun startServer() {
        if (isRunning) return
        isRunning = true

        executorService.execute {
            try {
                serverSocket = ServerSocket(SERVER_PORT)
                Log.d("TCPServerService", "Server started on port $SERVER_PORT")

                while (isRunning) {
                    try {
                        val clientSocket = serverSocket.accept() // Asteapta o conexiune de la client
                        Log.d("TCPServerService", "New client connected: ${clientSocket.inetAddress.hostAddress}")

                        // Creeaza un handler nou pentru fiecare client
                        val clientHandler = ClientHandler(clientSocket) { message, handler ->
                            // Trimite mesajul primit la toti ceilalti clienti
                            broadcastMessage("Client ${handler.clientId}: $message", handler)
                        }
                        clientHandlers.add(clientHandler)
                        executorService.execute(clientHandler)

                    } catch (e: IOException) {
                        if (isRunning) {
                            Log.e("TCPServerService", "Error accepting client connection", e)
                        }
                    }
                }
            } catch (e: IOException) {
                Log.e("TCPServerService", "Could not start server on port $SERVER_PORT", e)
            } finally {
                stopServer()
            }
        }
    }

    // Trimite un mesaj catre toti clientii, cu exceptia celui care a trimis mesajul initial
    private fun broadcastMessage(message: String, exclude: ClientHandler) {
        synchronized(clientHandlers) {
            clientHandlers.forEach { handler ->
                if (handler != exclude && handler.isConnected()) {
                    handler.sendMessage(message)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("TCPServerService", "Service is being destroyed...")
        stopServer()
        executorService.shutdownNow()
    }

    private fun stopServer() {
        isRunning = false
        try {
            if (::serverSocket.isInitialized && !serverSocket.isClosed) {
                serverSocket.close()
            }
        } catch (e: IOException) {
            Log.e("TCPServerService", "Error closing server socket", e)
        }
        synchronized(clientHandlers) {
            clientHandlers.forEach { it.closeConnection() }
            clientHandlers.clear()
        }
        Log.d("TCPServerService", "Server stopped.")
    }

    override fun onBind(intent: Intent?): IBinder? {
        // Nu permitem legarea la serviciu (binding), deci returnam null
        return null
    }

    // Clasa interna pentru a gestiona fiecare client conectat pe un thread separat
    private inner class ClientHandler(
        private val socket: Socket,
        private val onMessageReceived: (String, ClientHandler) -> Unit
    ) : Runnable {
        private var dataInputStream: DataInputStream? = null
        private var dataOutputStream: DataOutputStream? = null
        val clientId = socket.remoteSocketAddress.toString()

        init {
            try {
                dataInputStream = DataInputStream(socket.getInputStream())
                dataOutputStream = DataOutputStream(socket.getOutputStream())
            } catch (e: IOException) {
                Log.e("ClientHandler", "Error initializing streams for $clientId", e)
                closeConnection()
            }
        }

        override fun run() {
            try {
                // Bucla de ascultare a mesajelor
                while (socket.isConnected) {
                    val message = dataInputStream?.readUTF()
                    if (message != null) {
                        Log.d("ClientHandler", "Message from $clientId: $message")
                        // Trimite ecoul înapoi la client
                        sendMessage("Echo: $message")
                        // Notifica serverul despre mesajul primit
                        onMessageReceived(message, this)
                    } else {
                        break // Stream-ul s-a închis
                    }
                }
            } catch (e: IOException) {
                Log.d("ClientHandler", "Client $clientId disconnected.")
            } finally {
                closeConnection()
            }
        }

        fun sendMessage(message: String) {
            executorService.execute {
                try {
                    dataOutputStream?.writeUTF(message)
                    dataOutputStream?.flush()
                    Log.d("ClientHandler", "Sent message to $clientId: $message")
                } catch (e: IOException) {
                    Log.e("ClientHandler", "Error sending message to $clientId", e)
                    closeConnection()
                }
            }
        }

        fun isConnected(): Boolean {
            return socket.isConnected && !socket.isClosed
        }

        fun closeConnection() {
            try {
                dataInputStream?.close()
                dataOutputStream?.close()
                if (!socket.isClosed) {
                    socket.close()
                }
            } catch (e: IOException) {
                Log.e("ClientHandler", "Error closing client connection for $clientId", e)
            }
        }
    }
}
