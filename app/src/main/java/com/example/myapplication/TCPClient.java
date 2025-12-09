package com.example.myapplication;

import java.io.*;
import java.net.*;

public class TCPClient {
    public static void main(String[] args) {
        // Conectare la localhost, deoarece am făcut port forwarding
        // Asigură-te că ai rulat "adb forward tcp:8910 tcp:8910"
        String serverIP = "127.0.0.1"; 
        int serverPort = 8910;

        System.out.println("Attempting to connect to " + serverIP + ":" + serverPort + "...");

        try (Socket socket = new Socket(serverIP, serverPort);
             DataInputStream input = new DataInputStream(socket.getInputStream());
             DataOutputStream output = new DataOutputStream(socket.getOutputStream());
             BufferedReader reader = new BufferedReader(new InputStreamReader(System.in))) {

            System.out.println("✓ Connected to server. You can start sending messages.");

            // Thread pentru a asculta mesajele de la server
            new Thread(() -> {
                try {
                    while (true) {
                        String serverMessage = input.readUTF();
                        System.out.println("📥 Server: " + serverMessage);
                    }
                } catch (IOException e) {
                    System.out.println("✗ Connection to the server was lost.");
                    System.exit(0);
                }
            }).start();

            // Citeste input de la utilizator si il trimite la server
            String line;
            System.out.print("📤 You: ");
            while ((line = reader.readLine()) != null) {
                output.writeUTF(line);
                output.flush();
                System.out.print("📤 You: ");
            }

        } catch (UnknownHostException ex) {
            System.out.println("✗ Server not found: " + ex.getMessage());
        } catch (IOException ex) {
            System.out.println("✗ I/O error (Is the server running and port forwarded?): " + ex.getMessage());
        }
    }
}
