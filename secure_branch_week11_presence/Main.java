import java.io.BufferedReader;
import java.io.InputStreamReader;

public class Main {
    private static void printHelp() {
        System.out.println("Commands:");
        System.out.println("  /peers                       - list known peers");
        System.out.println("  /connect <id> <host> <port>  - connect to peer");
        System.out.println("  /msg <id> <text...>          - send chat message");
        System.out.println("  /broadcast <text...>         - send chat to all");
        System.out.println("  /file <id> <path>            - send file");
        System.out.println("  /quit                        - exit");
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("Usage: java Main <SelfId> <Port>");
            return;
        }
        String self = args[0];
        int port;
        try {
            port = Integer.parseInt(args[1]);
        } catch (NumberFormatException nfe) {
            System.out.println("Port must be an integer.");
            return;
        }

        PeerNode node = new PeerNode(self, port);
        node.start();

        System.out.println("Node " + self + " listening on " +
            (System.getenv().getOrDefault("BIND_ADDR", "127.0.0.1")) + ":" + port);
        printHelp();

        BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
        while (true) {
            System.out.print("> ");
            String line = br.readLine();
            if (line == null) break;
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split("\\s+");
            String cmd = parts[0];

            try {
                switch (cmd) {
                    case "/peers":
                        node.printPeers();
                        break;
                    case "/connect":
                        if (parts.length < 4) {
                            System.out.println("Usage: /connect <id> <host> <port>");
                            break;
                        }
                        String id = parts[1];
                        String host = parts[2];
                        int p = Integer.parseInt(parts[3]);
                        node.connect(id, host, p);
                        System.out.println("Connecting to " + id + " at " + host + ":" + p);
                        break;
                    case "/msg":
                        if (parts.length < 3) {
                            System.out.println("Usage: /msg <id> <text...>");
                            break;
                        }
                        String to = parts[1];
                        String msg = line.substring(line.indexOf(to) + to.length()).trim();
                        node.sendChat(to, msg);
                        break;
                    case "/broadcast":
                        if (parts.length < 2) {
                            System.out.println("Usage: /broadcast <text...>");
                            break;
                        }
                        String text = line.substring(cmd.length()).trim();
                        node.broadcastChat(text);
                        break;
                    case "/file":
                        if (parts.length < 3) {
                            System.out.println("Usage: /file <id> <path>");
                            break;
                        }
                        node.sendFile(parts[1], parts[2]);
                        break;
                    case "/quit":
                        node.shutdown();
                        return;
                    default:
                        System.out.println("Unknown command.");
                        printHelp();
                }
            } catch (Exception ex) {
                System.out.println("[Error] " + ex.getMessage());
            }
        }
    }
}
