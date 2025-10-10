import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ChatServer {
    private static final int PORT = 12345;
    private static Map<String, PrintWriter> clients = new ConcurrentHashMap<>();
    private static final String USERS_FILE = "users.txt";
    private static PrintWriter logWriter;
    private static final SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss");

    public static void main(String[] args) {
        System.out.println("Chat server started...");

        // Ensure users file exists
        File usersFile = new File(USERS_FILE);
        try {
            if (!usersFile.exists()) {
                usersFile.createNewFile();
                System.out.println("Created new users.txt file");
            }
        } catch (IOException e) {
            System.out.println("Could not create users file: " + e.getMessage());
            return;
        }

        // Setup log file
        try {
            logWriter = new PrintWriter(new FileWriter("chat.log", true), true);
            log("=== Server started at " + new Date() + " ===");
        } catch (IOException e) {
            System.out.println("Could not open log file: " + e.getMessage());
            return;
        }

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket socket = serverSocket.accept();
                new ClientHandler(socket).start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Generate a random salt */
    private static String generateSalt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    /** Hash password + salt with SHA-256 */
    private static String hashPassword(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt.getBytes());
            byte[] hashedBytes = md.digest(password.getBytes());
            return Base64.getEncoder().encodeToString(hashedBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Error hashing password", e);
        }
    }

    /** Register new user */
    private static synchronized boolean registerUser(String username, String password) throws IOException {
        try (BufferedReader reader = new BufferedReader(new FileReader(USERS_FILE))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(":");
                if (parts[0].equals(username)) {
                    return false; // already exists
                }
            }
        }

        String salt = generateSalt();
        String hashed = hashPassword(password, salt);

        try (FileWriter fw = new FileWriter(USERS_FILE, true);
             BufferedWriter bw = new BufferedWriter(fw);
             PrintWriter out = new PrintWriter(bw)) {
            out.println(username + ":" + salt + ":" + hashed);
        }
        return true;
    }

    /** Authenticate user */
    private static synchronized boolean authenticateUser(String username, String password) throws IOException {
        try (BufferedReader reader = new BufferedReader(new FileReader(USERS_FILE))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(":");
                if (parts.length == 3 && parts[0].equals(username)) {
                    String salt = parts[1];
                    String storedHash = parts[2];
                    String inputHash = hashPassword(password, salt);
                    return storedHash.equals(inputHash);
                }
            }
        }
        return false;
    }

    private static void log(String message) {
        logWriter.println("[" + sdf.format(new Date()) + "] " + message);
    }

    private static class ClientHandler extends Thread {
        private Socket socket;
        private String username;
        private PrintWriter out;
        private BufferedReader in;

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }

        public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                out = new PrintWriter(socket.getOutputStream(), true);

                // Login or Signup
                out.println("Do you have an account? (yes/no):");
                String choice = in.readLine();

                boolean authenticated = false;
                while (!authenticated) {
                    if ("yes".equalsIgnoreCase(choice)) {
                        out.println("Enter username:");
                        username = in.readLine();
                        out.println("Enter password:");
                        String password = in.readLine();

                        if (authenticateUser(username, password)) {
                            authenticated = true;
                            out.println("✅ Login successful. Welcome " + username + "!");
                        } else {
                            out.println("❌ Invalid username or password. Try again.");
                            choice = "yes";
                        }
                    } else if ("no".equalsIgnoreCase(choice)) {
                        out.println("Choose a username:");
                        username = in.readLine();
                        out.println("Choose a password:");
                        String password = in.readLine();

                        if (registerUser(username, password)) {
                            authenticated = true;
                            out.println("✅ Account created. Welcome " + username + "!");
                        } else {
                            out.println("❌ Username already exists. Try again.");
                            choice = "no";
                        }
                    } else {
                        out.println("Please type yes or no:");
                        choice = in.readLine();
                    }
                }

                clients.put(username, out);
                broadcast("❗ " + username + " joined the chat");

                String message;
                while ((message = in.readLine()) != null) {
                    if (message.startsWith("/w ")) {
                        String[] parts = message.split(" ", 3);
                        if (parts.length >= 3) {
                            String targetUser = parts[1];
                            String privateMsg = parts[2];
                            sendPrivate(username, targetUser, privateMsg);
                        } else {
                            out.println("Usage: /w <username> <message>");
                        }
                    } else if (message.equalsIgnoreCase("/users")) {
                        out.println("Online users: " + clients.keySet());
                    } else if (message.equalsIgnoreCase("/quit")) {
                        break;
                    } else {
                        String fullMsg = "[" + sdf.format(new Date()) + "] " + username + ": " + message;
                        broadcast(fullMsg);
                        log(fullMsg);
                    }
                }
            } catch (IOException e) {
                System.out.println("Error with client: " + e.getMessage());
            } finally {
                disconnect();
            }
        }

        private void broadcast(String message) {
            for (PrintWriter writer : clients.values()) {
                writer.println(message);
            }
            log(message);
        }

        private void sendPrivate(String fromUser, String toUser, String message) {
            PrintWriter writer = clients.get(toUser);
            String logMsg = "[PRIVATE] " + fromUser + " → " + toUser + ": " + message;
            if (writer != null) {
                writer.println("[PRIVATE] " + fromUser + ": " + message);
                out.println("[PRIVATE to " + toUser + "] " + message);
                log(logMsg);
            } else {
                out.println("User " + toUser + " not found.");
            }
        }

        private void disconnect() {
            if (username != null) {
                clients.remove(username);
                broadcast("❗ " + username + " left the chat");
            }
            try {
                socket.close();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }
}
