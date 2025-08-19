import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.regex.Pattern;

/*
 * ChatbotApp.java — Single-file Java chatbot with simple NLP (TF-IDF + cosine)
 * and a Swing GUI for real-time interaction. Includes:
 * - Rule engine for greetings, time/date, thanks, bye, help
 * - FAQ "training" set with TF-IDF similarity matching
 * - Ability to add new Q&A pairs at runtime and persist to CSV (faq.csv)
 * - Console fallback (run with argument --console)
 *
 * Compile:  javac ChatbotApp.java
 * Run GUI:  java ChatbotApp
 * Run CLI:  java ChatbotApp --console
 */

public class ChatbotApp {
    public static void main(String[] args) {
        ChatbotCore bot = new ChatbotCore();
        // Load saved FAQs if available; else seed defaults
        try { bot.loadFromCsv("faq.csv"); } catch (IOException ignored) {}
        if (bot.isTrainingEmpty()) bot.seedDefaultFaqs();
        bot.fit();

        if (args.length > 0 && "--console".equalsIgnoreCase(args[0])) {
            runConsole(bot);
        } else {
            SwingUtilities.invokeLater(() -> new ChatbotGUI(bot).setVisible(true));
        }
    }

    private static void runConsole(ChatbotCore bot) {
        System.out.println("=== Java NLP Chatbot (Console) ===");
        System.out.println("Type 'exit' to quit. Type 'help' for help.");
        Scanner sc = new Scanner(System.in);
        while (true) {
            System.out.print("You: ");
            String msg = sc.nextLine();
            if (msg == null) break;
            if (msg.trim().equalsIgnoreCase("exit")) break;
            String reply = bot.reply(msg);
            System.out.println("Bot: " + reply);
        }
        System.out.println("Goodbye!");
    }
}

// ---------------------------- CORE BOT ----------------------------
class ChatbotCore {
    private final RuleEngine rules = new RuleEngine();
    private final List<TrainingExample> training = new ArrayList<>();
    private final TfidfVectorizer vectorizer = new TfidfVectorizer();
    private double[][] tfidfMatrix = new double[0][0];

    public boolean isTrainingEmpty() { return training.isEmpty(); }

    public void seedDefaultFaqs() {
        addTraining("hi hello hey", "Hey! How can I help you today?");
        addTraining("what are your hours opening time close time", "We're open 9am–6pm, Mon–Sat (IST). Online support is 24/7.");
        addTraining("pricing cost price plans subscription", "We offer Free, Pro, and Business plans. Want details?");
        addTraining("refund return policy money back", "You can request a refund within 14 days of purchase.");
        addTraining("contact email phone support", "You can reach us at support@example.com or +91-00000-00000.");
        addTraining("shipping delivery time international", "Standard shipping: 5–7 business days. International: 7–14 days.");
        addTraining("order status track my order", "Share your order ID and I'll help track it.");
        addTraining("technical issue bug error not working", "Sorry about that! Try restarting. If it persists, I'll gather details to escalate.");
        addTraining("features list capabilities what can you do", "I can help with FAQs, tracking, and basic troubleshooting.");
        addTraining("thank you thanks", "You're welcome! 😊");
        addTraining("goodbye bye see you", "Bye! Have a great day.");
    }

    public void addTraining(String question, String answer) {
        training.add(new TrainingExample(question, answer));
    }

    public void fit() {
        List<String> docs = new ArrayList<>();
        for (TrainingExample ex : training) docs.add(ex.question);
        vectorizer.fit(docs);
        tfidfMatrix = new double[docs.size()][];
        for (int i = 0; i < docs.size(); i++) {
            tfidfMatrix[i] = vectorizer.transformToVector(docs.get(i));
        }
    }

    public String reply(String userText) {
        String rule = rules.tryMatch(userText);
        if (rule != null) return rule;

        // ML-like similarity on FAQs
        if (training.isEmpty()) return "I don't have training data yet. Please add some FAQs.";
        double[] v = vectorizer.transformToVector(userText);
        int bestIdx = -1; double bestScore = -1;
        for (int i = 0; i < tfidfMatrix.length; i++) {
            double score = cosine(tfidfMatrix[i], v);
            if (score > bestScore) { bestScore = score; bestIdx = i; }
        }
        // Threshold to decide if we "know" the answer
        if (bestScore >= 0.20) {
            String ans = training.get(bestIdx).answer;
            // Optionally append a confidence hint
            return ans + (bestScore < 0.35 ? "\n(Guessing based on similar question — if I missed, you can teach me.)" : "");
        }
        return "I'm not sure about that yet. You can teach me: click +Add FAQ or type 'teach: question => answer'.";
    }

    public void teachFromLine(String teachLine) {
        // format: teach: question => answer
        String body = teachLine.substring(6).trim(); // after 'teach:'
        String[] parts = body.split("=>", 2);
        if (parts.length == 2) {
            String q = parts[0].trim();
            String a = parts[1].trim();
            addTraining(q, a);
            fit();
        }
    }

    public void saveToCsv(String path) throws IOException {
        try (PrintWriter out = new PrintWriter(new OutputStreamWriter(new FileOutputStream(path), StandardCharsets.UTF_8))) {
            out.println("question,answer");
            for (TrainingExample ex : training) {
                out.println(csvEscape(ex.question) + "," + csvEscape(ex.answer));
            }
        }
    }

    public void loadFromCsv(String path) throws IOException {
        Path p = Path.of(path);
        if (!Files.exists(p)) return;
        List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
        training.clear();
        boolean headerSkipped = false;
        for (String line : lines) {
            if (!headerSkipped) { headerSkipped = true; continue; }
            if (line.isBlank()) continue;
            String[] parts = csvParse(line);
            if (parts.length >= 2) addTraining(parts[0], parts[1]);
        }
        fit();
    }

    private static String csvEscape(String s) {
        String v = s.replace("\"", "\"\"");
        return '"' + v + '"';
    }
    private static String[] csvParse(String line) {
        // very small CSV parser for two quoted fields
        List<String> out = new ArrayList<>();
        boolean inQuote = false; StringBuilder sb = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuote && i + 1 < line.length() && line.charAt(i + 1) == '"') { sb.append('"'); i++; }
                else inQuote = !inQuote;
            } else if (c == ',' && !inQuote) { out.add(sb.toString()); sb.setLength(0); }
            else sb.append(c);
        }
        out.add(sb.toString());
        return out.toArray(new String[0]);
    }

    private static double cosine(double[] a, double[] b) {
        double dot = 0, na = 0, nb = 0;
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            double ai = i < a.length ? a[i] : 0;
            double bi = i < b.length ? b[i] : 0;
            dot += ai * bi; na += ai * ai; nb += bi * bi;
        }
        if (na == 0 || nb == 0) return 0;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}

// ---------------------------- RULE ENGINE ----------------------------
class RuleEngine {
    private record Rule(Pattern pattern, String response) {}
    private final List<Rule> rules = new ArrayList<>();

    public RuleEngine() {
        rules.add(new Rule(Pattern.compile("^(hi|hello|hey)(.*)$", Pattern.CASE_INSENSITIVE), "Hi! 👋"));
        rules.add(new Rule(Pattern.compile("(what.*time|current.*time)", Pattern.CASE_INSENSITIVE), () ->
                "It's " + LocalTime.now().format(DateTimeFormatter.ofPattern("hh:mm a")) + ".").toStringRule());
        rules.add(new Rule(Pattern.compile("(date|today)\b", Pattern.CASE_INSENSITIVE), () ->
                "Today is " + LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM d, yyyy")) + ".").toStringRule());
        rules.add(new Rule(Pattern.compile("^(help|what can you do)\b", Pattern.CASE_INSENSITIVE),
                "I answer FAQs, track simple intents, and you can teach me new ones using: teach: question => answer"));
        rules.add(new Rule(Pattern.compile("(thank you|thanks)\b", Pattern.CASE_INSENSITIVE), "Anytime! 😊"));
        rules.add(new Rule(Pattern.compile("(bye|goodbye|see you)\b", Pattern.CASE_INSENSITIVE), "Goodbye! 👋"));
    }

    public String tryMatch(String text) {
        for (Rule r : rules) {
            if (r.pattern.matcher(text).find()) return r.response;
        }
        // extra: small small-talk easter eggs
        if (text.toLowerCase(Locale.ROOT).contains("time now")) {
            return "It's " + LocalTime.now().format(DateTimeFormatter.ofPattern("hh:mm a")) + ".";
        }
        if (text.equalsIgnoreCase("ping")) return "pong";
        return null;
    }
}

// utility to allow lambda-to-string for rules
interface ToStringRule { String get(); default String toStringRule(){ return get(); } }

// ---------------------------- DATA MODEL ----------------------------
class TrainingExample { public final String question; public final String answer; TrainingExample(String q, String a){ this.question=q; this.answer=a; } }

// ---------------------------- NLP: TF-IDF ----------------------------
class TfidfVectorizer {
    private final TextUtils utils = new TextUtils();
    private final Map<String, Integer> vocabIndex = new LinkedHashMap<>();
    private final Map<String, Integer> df = new HashMap<>();
    private int vocabSize = 0;
    private int docCount = 0;

    public void fit(List<String> docs) {
        vocabIndex.clear(); df.clear(); docCount = docs.size();
        for (String doc : docs) {
            Set<String> seen = new HashSet<>();
            List<String> tokens = utils.tokens(doc);
            for (String t : tokens) {
                if (!vocabIndex.containsKey(t)) vocabIndex.put(t, vocabSize++);
                if (seen.add(t)) df.put(t, df.getOrDefault(t, 0) + 1);
            }
        }
    }

    public double[] transformToVector(String doc) {
        double[] vec = new double[vocabSize];
        List<String> tokens = utils.tokens(doc);
        Map<String, Integer> tf = new HashMap<>();
        for (String t : tokens) tf.put(t, tf.getOrDefault(t, 0) + 1);
        for (Map.Entry<String,Integer> e : tf.entrySet()) {
            String t = e.getKey();
            Integer idx = vocabIndex.get(t);
            if (idx == null) continue; // unseen word
            double termFreq = e.getValue();
            double idf = Math.log(1 + (double)docCount / (1 + df.getOrDefault(t, 0)));
            vec[idx] = termFreq * idf;
        }
        // L2 normalize
        double norm = 0; for (double v : vec) norm += v*v; norm = Math.sqrt(norm);
        if (norm > 0) for (int i=0;i<vec.length;i++) vec[i] /= norm;
        return vec;
    }
}

class TextUtils {
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "a","an","the","and","or","but","if","then","else","is","are","am","i","you","we","they","he","she","it","to","of","in","on","for","with","at","by","from","as","that","this","these","those","be","can","do","does","did","what","when","where","how","why","which"
    ));

    public List<String> tokens(String text) {
        if (text == null) return Collections.emptyList();
        String lower = text.toLowerCase(Locale.ROOT);
        // keep letters and numbers, split on non-word, basic normalize
        String[] raw = lower.replaceAll("[^a-z0-9 ]", " ").split("\\s+");
        List<String> out = new ArrayList<>();
        for (String w : raw) {
            if (w.isBlank()) continue;
            if (STOP.contains(w)) continue;
            out.add(stem(w));
        }
        return out;
    }

    // tiny stemmer: plurals and common suffixes
    private String stem(String w) {
        if (w.length() > 3 && w.endsWith("es")) return w.substring(0, w.length()-2);
        if (w.length() > 3 && w.endsWith("s")) return w.substring(0, w.length()-1);
        if (w.endsWith("ing") && w.length() > 5) return w.substring(0, w.length()-3);
        if (w.endsWith("ed") && w.length() > 4) return w.substring(0, w.length()-2);
        return w;
    }
}

// ---------------------------- GUI ----------------------------
class ChatbotGUI extends JFrame {
    private final ChatbotCore bot;
    private final JTextArea transcript = new JTextArea();
    private final JTextField input = new JTextField();

    ChatbotGUI(ChatbotCore bot) {
        super("AI Chatbot (Java + NLP)");
        this.bot = bot;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(760, 560);
        setLocationRelativeTo(null);

        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        transcript.setMargin(new Insets(8,8,8,8));

        JScrollPane scroll = new JScrollPane(transcript);
        JPanel bottom = new JPanel(new BorderLayout(8,8));
        bottom.setBorder(new EmptyBorder(8,8,8,8));

        JButton send = new JButton("Send");
        JButton addFaq = new JButton("+ Add FAQ");
        JButton save = new JButton("Save");
        JButton load = new JButton("Load");

        bottom.add(input, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(addFaq); buttons.add(load); buttons.add(save); buttons.add(send);
        bottom.add(buttons, BorderLayout.EAST);

        add(scroll, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        send.addActionListener(this::onSend);
        input.addKeyListener(new EnterToSend(send));

        addFaq.addActionListener(e -> onAddFaq());
        save.addActionListener(e -> onSave());
        load.addActionListener(e -> onLoad());

        appendSystem("Hello! Ask me something, or teach me with:\n  teach: question => answer");
    }

    private void onSend(ActionEvent e) {
        String msg = input.getText().trim();
        if (msg.isEmpty()) return;
        input.setText("");
        appendUser(msg);
        if (msg.toLowerCase(Locale.ROOT).startsWith("teach:")) {
            bot.teachFromLine(msg);
            appendBot("Learned! Thanks for teaching me.");
            return;
        }
        String reply = bot.reply(msg);
        appendBot(reply);
    }

    private void onAddFaq() {
        JTextField q = new JTextField();
        JTextField a = new JTextField();
        Object[] form = {"Question (patterns/keywords):", q, "Answer:", a};
        int ok = JOptionPane.showConfirmDialog(this, form, "Add FAQ", JOptionPane.OK_CANCEL_OPTION);
        if (ok == JOptionPane.OK_OPTION) {
            if (!q.getText().isBlank() && !a.getText().isBlank()) {
                bot.addTraining(q.getText().trim(), a.getText().trim());
                bot.fit();
                appendSystem("Added new FAQ and retrained.");
            }
        }
    }

    private void onSave() {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("faq.csv"));
        if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try { bot.saveToCsv(fc.getSelectedFile().getAbsolutePath()); appendSystem("Saved FAQs."); }
            catch (IOException ex) { appendSystem("Save failed: " + ex.getMessage()); }
        }
    }

    private void onLoad() {
        JFileChooser fc = new JFileChooser();
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            try { bot.loadFromCsv(fc.getSelectedFile().getAbsolutePath()); appendSystem("Loaded FAQs and retrained."); }
            catch (IOException ex) { appendSystem("Load failed: " + ex.getMessage()); }
        }
    }

    private void appendUser(String text) { append("You", text); }
    private void appendBot(String text) { append("Bot", text); }
    private void appendSystem(String text) { append("System", text); }

    private void append(String who, String text) {
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
        transcript.append("[" + ts + "] " + who + ":\n" + text + "\n\n");
        transcript.setCaretPosition(transcript.getDocument().getLength());
    }

    private static class EnterToSend extends KeyAdapter {
        private final JButton target;
        EnterToSend(JButton target){ this.target = target; }
        @Override public void keyPressed(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.VK_ENTER && (e.isShiftDown())) return; // allow Shift+Enter for newline
            if (e.getKeyCode() == KeyEvent.VK_ENTER) target.doClick();
        }
    }
}
