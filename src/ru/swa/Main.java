package ru.swa;

//TIP To <b>Run</b> code, press <shortcut actionId="Run"/> or
// click the <icon src="AllIcons.Actions.Execute"/> icon in the gutter.
public class Main {
    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.out.println("Usage: java VoiceClient <serverHost> <serverTcpPort> <localUdpPort> <username>");
            System.out.println("Example: java VoiceClient 127.0.0.1 60000 60010 alice");
            return;
        }
        String host = args[0];
        int tcp = Integer.parseInt(args[1]);
        int udpLocal = Integer.parseInt(args[2]);
        String name = args[3];

        VoiceClient client = new VoiceClient(host, tcp, udpLocal, name);
        client.start();
    }
}