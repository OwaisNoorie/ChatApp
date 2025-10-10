import java.awt.*;
import java.io.*;
import java.net.*;
import javax.swing.*;

public class ChatClientGUI {
    private JFrame loginFrame, chatFrame;
    private JTextField usernameField;
    private JPasswordField passwordField;
    private JTextArea chatArea;
    private JTextField inputField;
    private JButton sendButton, loginButton, signupButton;

    private Socket socket;
    private BufferedReader reader;
    private PrintWriter writer;

    // Server details
    private String serverAddress = "localhost"; // change if server runs elsewhere
    private int serverPort = 12345;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(ChatClientGUI::new);
    }

    public ChatClientGUI() {
        showLoginWindow();
    }

    /** First window: Login / Signup **/
    private void showLoginWindow() {
        loginFrame = new JFrame("Login / Signup");
        loginFrame.setSize(300, 150);
        loginFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        loginFrame.setLayout(new GridLayout(3, 2, 5, 5));

        JLabel userLabel = new JLabel("Username:");
        usernameField = new JTextField();
        JLabel passLabel = new JLabel("Password:");
        passwordField = new JPasswordField();

        loginButton = new JButton("Login");
        signupButton = new JButton("Signup");

        loginFrame.add(userLabel);
        loginFrame.add(usernameField);
        loginFrame.add(passLabel);
        loginFrame.add(passwordField);
        loginFrame.add(loginButton);
        loginFrame.add(signupButton);

        loginButton.addActionListener(e -> connectAndAuth("yes"));
        signupButton.addActionListener(e -> connectAndAuth("no"));

        loginFrame.setVisible(true);
    }

    /** Connects to server and sends login/signup flow **/
    private void connectAndAuth(String mode) {
        try {
            socket = new Socket(serverAddress, serverPort);
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            writer = new PrintWriter(socket.getOutputStream(), true);

            // server asks: "Do you have an account? (yes/no):"
            reader.readLine();
            writer.println(mode);

            String username = usernameField.getText().trim();
            String password = new String(passwordField.getPassword()).trim();

            if (mode.equals("yes")) { // login
                reader.readLine(); // "Enter username:"
                writer.println(username);
                reader.readLine(); // "Enter password:"
                writer.println(password);
            } else { // signup
                reader.readLine(); // "Choose a username:"
                writer.println(username);
                reader.readLine(); // "Choose a password:"
                writer.println(password);
            }

            String response = reader.readLine();
            if (response != null && response.contains("✅")) {
                loginFrame.dispose();
                showChatWindow(username);
                new Thread(new IncomingReader()).start();
            } else {
                JOptionPane.showMessageDialog(loginFrame, response);
                socket.close();
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(loginFrame, "Error: " + e.getMessage());
        }
    }

    /** Main chat window **/
    private void showChatWindow(String username) {
        chatFrame = new JFrame("Chat - " + username);
        chatFrame.setSize(500, 400);
        chatFrame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        chatArea = new JTextArea();
        chatArea.setEditable(false);
        JScrollPane scrollPane = new JScrollPane(chatArea);

        inputField = new JTextField();
        sendButton = new JButton("Send");

        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.add(inputField, BorderLayout.CENTER);
        bottomPanel.add(sendButton, BorderLayout.EAST);

        chatFrame.add(scrollPane, BorderLayout.CENTER);
        chatFrame.add(bottomPanel, BorderLayout.SOUTH);

        sendButton.addActionListener(e -> sendMessage());
        inputField.addActionListener(e -> sendMessage());

        chatFrame.setVisible(true);
    }

    private void sendMessage() {
        String message = inputField.getText().trim();
        if (!message.isEmpty()) {
            writer.println(message);
            inputField.setText("");
        }
    }

    class IncomingReader implements Runnable {
        public void run() {
            String msg;
            try {
                while ((msg = reader.readLine()) != null) {
                    chatArea.append(msg + "\n");
                }
            } catch (Exception e) {
                chatArea.append("Disconnected.\n");
            }
        }
    }
}
