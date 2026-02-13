package ru.swa;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.*;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.util.Scanner;

public class VoiceClient {
    private static final float SAMPLE_RATE = 8000.0f;
    private static final int SAMPLE_SIZE_BITS = 16;
    private static final int CHANNELS = 2;
    private static final boolean SIGNED = true;
    private static final boolean BIG_ENDIAN = false;

    private final String serverHost;
    private final int serverTcpPort;
    private final int localUdpPort;
    private final String username;

    private Socket tcpSocket;
    private BufferedReader tcpIn;
    private BufferedWriter tcpOut;

    private DatagramSocket udpSocket;
    private int clientId = -1;

    private volatile boolean running = true;

    public VoiceClient(String serverHost, int serverTcpPort, int localUdpPort, String username) {
        this.serverHost = serverHost;
        this.serverTcpPort = serverTcpPort;
        this.localUdpPort = localUdpPort;
        this.username = username;
    }

    public void start() throws Exception {
        tcpSocket = new Socket(serverHost, serverTcpPort);
        tcpIn = new BufferedReader(new InputStreamReader(tcpSocket.getInputStream()));
        tcpOut = new BufferedWriter(new OutputStreamWriter(tcpSocket.getOutputStream()));

        // open UDP socket bound to local port (to receive)
        udpSocket = new DatagramSocket(localUdpPort);

        // send HELLO
        sendTcp("HELLO " + username + " " + localUdpPort);
        String welcome = tcpIn.readLine();
        if (welcome == null || !welcome.startsWith("WELCOME ")) {
            throw new IOException("Bad welcome: " + welcome);
        }
        clientId = Integer.parseInt(welcome.split(" ")[1]);
        System.out.println("Connected. clientId=" + clientId);

        // Start audio threads
        new Thread(this::udpReceiveLoop, "audio-recv").start();
        new Thread(this::audioSendLoop, "audio-send").start();

        // console loop for commands
        Scanner sc = new Scanner(System.in);
        System.out.println("Commands: CREATE <room>, JOIN <room>, LEAVE, LIST, QUIT");
        while (running && sc.hasNextLine()) {
            String line = sc.nextLine().trim();
            if (line.isEmpty()) continue;
            sendTcp(line);
            if (line.equals("QUIT")) {
                running = false;
                break;
            }
            // print server response(s) if any
            // read one line (server replies OK/ERROR or ROOMS)
            try {
                String resp = tcpIn.readLine();
                if (resp != null) System.out.println("SERVER: " + resp);
            } catch (IOException ignored) {}
        }

        shutdown();
    }

    private void sendTcp(String line) throws IOException {
        tcpOut.write(line + "\n");
        tcpOut.flush();
    }

    private void udpReceiveLoop() {
        // Setup audio playback
        AudioFormat format = new AudioFormat(SAMPLE_RATE, SAMPLE_SIZE_BITS, CHANNELS, SIGNED, BIG_ENDIAN);
        SourceDataLine speakers = null;
        try {
            speakers = AudioSystem.getSourceDataLine(format);
            speakers.open(format);
            speakers.start();

            byte[] buf = new byte[2048];
            DatagramPacket dp = new DatagramPacket(buf, buf.length);
            while (running) {
                udpSocket.receive(dp);
                if (dp.getLength() <= 4) continue;
                // first 4 bytes = senderId (big endian)
                int senderId = ((buf[0] & 0xFF) << 24) | ((buf[1] & 0xFF) << 16) |
                        ((buf[2] & 0xFF) << 8) | (buf[3] & 0xFF);
                // audio payload follows
                speakers.write(buf, 4, dp.getLength() - 4);
            }
        } catch (Exception e) {
            if (running) e.printStackTrace();
        } finally {
            if (speakers != null) {
                speakers.drain();
                speakers.close();
            }
        }
    }
    private void audioSendLoop() {
        AudioFormat format = new AudioFormat(SAMPLE_RATE, SAMPLE_SIZE_BITS, CHANNELS, SIGNED, BIG_ENDIAN);
        TargetDataLine mic = null;
        try {
            mic = AudioSystem.getTargetDataLine(format);
            mic.open(format);
            mic.start();

            DatagramSocket sendSocket = new DatagramSocket(); // ephemeral local port for sending
            InetAddress serverAddr = InetAddress.getByName(serverHost);

            int audioBuf = 512;
            byte[] audio = new byte[audioBuf];
            byte[] outBuf = new byte[4 + audioBuf];

            while (running) {
                int read = mic.read(audio, 0, audio.length);
                if (read <= 0) continue;
                // prefix clientId (big-endian)
                outBuf[0] = (byte) ((clientId >> 24) & 0xFF);
                outBuf[1] = (byte) ((clientId >> 16) & 0xFF);
                outBuf[2] = (byte) ((clientId >> 8) & 0xFF);
                outBuf[3] = (byte) (clientId & 0xFF);
                System.arraycopy(audio, 0, outBuf, 4, read);
                DatagramPacket dp = new DatagramPacket(outBuf, 4 + read, serverAddr, 30001);
                sendSocket.send(dp);
                // small sleep to avoid flooding (optional)
                // Thread.sleep(1);
            }

            sendSocket.close();
        } catch (Exception e) {
            if (running) e.printStackTrace();
        } finally {
            if (mic != null) mic.close();
        }
    }

    private void shutdown() {
        running = false;
        try { if (tcpSocket != null) tcpSocket.close(); } catch (IOException ignored) {}
        if (udpSocket != null) udpSocket.close();
        System.out.println("Client stopped.");
    }


}
