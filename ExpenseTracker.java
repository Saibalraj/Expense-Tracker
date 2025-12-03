// ExpenseTrackerApp.java
// Single-file Expense Tracker with Swing UI, CSV storage, dashboard, categories, recurring, admin.

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.List;
import java.util.stream.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;

/**
 * ExpenseTrackerApp - single-file Swing expense tracker
 */
public class ExpenseTracker {

    /* ----------------------------
       File names & formats
       ---------------------------- */
    private static final Path USERS_CSV = Paths.get("users.csv");
    private static final Path CATEGORIES_CSV = Paths.get("categories.csv");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /* ----------------------------
       In-memory data structures
       ---------------------------- */
    static class User {
        String username;
        String password;
        boolean isAdmin;
        User(String u, String p, boolean a) { username=u; password=p; isAdmin=a; }
    }

    static class Category {
        String name;
        Double monthlyBudget; // nullable
        Category(String name, Double budget) { this.name = name; this.monthlyBudget = budget; }
    }

    static class Expense {
        String id;
        LocalDate date;
        double amount;
        String category;
        String notes;
        boolean recurring;
        Expense(String id, LocalDate date, double amount, String category, String notes, boolean recurring) {
            this.id = id; this.date = date; this.amount = amount; this.category = category; this.notes = notes; this.recurring = recurring;
        }
    }

    static class Recurring {
        String id;
        int dayOfMonth;
        double amount;
        String category;
        String notes;
        Recurring(String id, int dayOfMonth, double amount, String category, String notes) {
            this.id=id; this.dayOfMonth=dayOfMonth; this.amount=amount; this.category=category; this.notes=notes;
        }
    }

    // loaded maps & lists
    private final Map<String, User> users = new HashMap<>();
    private final List<Category> categories = new ArrayList<>();
    // per-user collections are loaded on login
    private List<Expense> expenses = new ArrayList<>();
    private List<Recurring> recurrings = new ArrayList<>();

    // UI
    private JFrame frame;
    private CardLayout cards;
    private JPanel root;

    // login fields
    private JTextField loginUser;
    private JPasswordField loginPass;

    // current user
    private User currentUser = null;

    // dashboard labels/cards
    private JLabel lblToday, lblMonth, lblAllTime, lblBiggest;
    private JLabel budgetAlertLabel;

    // expense table
    private DefaultTableModel expenseTableModel;
    private JTable expenseTable;

    // category table
    private DefaultTableModel categoryTableModel;
    private JTable categoryTable;

    // recurring table
    private DefaultTableModel recurringTableModel;
    private JTable recurringTable;

    // file paths per user
    private Path expensesCsvFor(User u) { return Paths.get("expenses_" + u.username + ".csv"); }
    private Path recurringCsvFor(User u) { return Paths.get("recurring_" + u.username + ".csv"); }

    /* ----------------------------
       Constructor & application boot
       ---------------------------- */
    public ExpenseTracker() {
        loadUsers();            // loads users.csv
        loadCategories();       // loads categories.csv (global)
        ensureDefaultAdmin();
        SwingUtilities.invokeLater(this::buildUI);
    }

    private void ensureDefaultAdmin() {
        if (!users.containsKey("admin")) {
            users.put("admin", new User("admin", "admin123", true));
            saveUsers();
        }
    }

    /* ----------------------------
       Persistence: Users & Categories
       ---------------------------- */
    private void loadUsers() {
        users.clear();
        try {
            if (!Files.exists(USERS_CSV)) return;
            List<String> lines = Files.readAllLines(USERS_CSV, StandardCharsets.UTF_8);
            for (String ln : lines) {
                if (ln.trim().isEmpty()) continue;
                String[] p = ln.split(",", -1);
                String u = p[0].trim();
                String pass = p.length>1 ? p[1] : "";
                boolean a = p.length>2 && Boolean.parseBoolean(p[2].trim());
                users.put(u, new User(u, pass, a));
            }
        } catch (Exception e) { e.printStackTrace(); }
    }

    private void saveUsers() {
        try {
            List<String> lines = users.values().stream()
                    .map(u -> u.username + "," + (u.password==null? "" : u.password) + "," + u.isAdmin)
                    .collect(Collectors.toList());
            Files.write(USERS_CSV, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (Exception e) { e.printStackTrace(); }
    }

    private void loadCategories() {
        categories.clear();
        try {
            if (!Files.exists(CATEGORIES_CSV)) return;
            List<String> lines = Files.readAllLines(CATEGORIES_CSV, StandardCharsets.UTF_8);
            for (String ln : lines) {
                if (ln.trim().isEmpty()) continue;
                String[] p = ln.split(",", -1);
                String name = p[0].trim();
                Double budget = null;
                if (p.length>1 && !p[1].trim().isEmpty()) {
                    try { budget = Double.parseDouble(p[1].trim()); } catch (Exception ex) { budget = null; }
                }
                categories.add(new Category(name, budget));
            }
        } catch (Exception e) { e.printStackTrace(); }
    }

    private void saveCategories() {
        try {
            List<String> lines = categories.stream()
                .map(c -> c.name + "," + (c.monthlyBudget==null ? "" : c.monthlyBudget))
                .collect(Collectors.toList());
            Files.write(CATEGORIES_CSV, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (Exception e) { e.printStackTrace(); }
    }

    /* ----------------------------
       Per-user persistence (expenses, recurring)
       ---------------------------- */
    private void loadUserData(User u) {
        expenses.clear();
        recurrings.clear();
        Path exp = expensesCsvFor(u);
        Path rec = recurringCsvFor(u);
        try {
            if (Files.exists(exp)) {
                List<String> lines = Files.readAllLines(exp, StandardCharsets.UTF_8);
                for (String ln : lines) {
                    if (ln.trim().isEmpty()) continue;
                    // id,date,amount,category,notes,isRecurring
                    String[] p = splitCsvLine(ln);
                    if (p.length < 6) continue;
                    String id = p[0];
                    LocalDate d = LocalDate.parse(p[1], DATE_FMT);
                    double amount = Double.parseDouble(p[2]);
                    String cat = p[3];
                    String notes = p[4];
                    boolean recurring = Boolean.parseBoolean(p[5]);
                    expenses.add(new Expense(id, d, amount, cat, notes, recurring));
                }
            }
        } catch (Exception e) { e.printStackTrace(); }

        try {
            if (Files.exists(rec)) {
                List<String> lines = Files.readAllLines(rec, StandardCharsets.UTF_8);
                for (String ln : lines) {
                    if (ln.trim().isEmpty()) continue;
                    // id,dayOfMonth,amount,category,notes
                    String[] p = splitCsvLine(ln);
                    if (p.length < 5) continue;
                    String id = p[0];
                    int dom = Integer.parseInt(p[1]);
                    double amount = Double.parseDouble(p[2]);
                    String cat = p[3];
                    String notes = p[4];
                    recurrings.add(new Recurring(id, dom, amount, cat, notes));
                }
            }
        } catch (Exception e) { e.printStackTrace(); }

        // Ensure recurring for this month (simple approach)
        applyRecurringForCurrentMonth(u);
    }

    private void saveUserExpenses(User u) {
        try {
            Path out = expensesCsvFor(u);
            List<String> lines = expenses.stream()
                    .map(ex -> escapeCsv(ex.id) + "," + ex.date.format(DATE_FMT) + "," + ex.amount + "," + escapeCsv(ex.category) + "," + escapeCsv(ex.notes) + "," + ex.recurring)
                    .collect(Collectors.toList());
            Files.write(out, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (Exception e) { e.printStackTrace(); }
    }

    private void saveUserRecurrings(User u) {
        try {
            Path out = recurringCsvFor(u);
            List<String> lines = recurrings.stream()
                    .map(r -> escapeCsv(r.id) + "," + r.dayOfMonth + "," + r.amount + "," + escapeCsv(r.category) + "," + escapeCsv(r.notes))
                    .collect(Collectors.toList());
            Files.write(out, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (Exception e) { e.printStackTrace(); }
    }

    // Simple CSV helpers to handle commas/quotes
    private static String escapeCsv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static String[] splitCsvLine(String line) {
        // Minimal CSV split that supports quoted fields with commas
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        for (int i=0;i<line.length();i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuote && i+1 < line.length() && line.charAt(i+1) == '"') { cur.append('"'); i++; }
                else inQuote = !inQuote;
            } else if (ch == ',' && !inQuote) {
                out.add(cur.toString());
                cur.setLength(0);
            } else cur.append(ch);
        }
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }

    /* ----------------------------
       Recurring handling (simple)
       ---------------------------- */
    private void applyRecurringForCurrentMonth(User u) {
        if (recurrings.isEmpty()) return;
        LocalDate now = LocalDate.now();
        for (Recurring r : recurrings) {
            // determine the day in month (clamp)
            int dom = Math.min(r.dayOfMonth, now.lengthOfMonth());
            LocalDate d = LocalDate.of(now.getYear(), now.getMonth(), dom);
            // check if an expense with matching recurring id and month exists (we mark recurring=true and put unique ids for each expense)
            boolean exists = expenses.stream().anyMatch(ex ->
                ex.recurring && ex.date.getYear()==d.getYear() && ex.date.getMonth()==d.getMonth() && ex.category.equals(r.category) && Math.abs(ex.amount - r.amount) < 0.001 && ex.notes.equals(r.notes)
            );
            if (!exists) {
                String id = "E" + (expenses.size()+1) + "_R" + r.id;
                expenses.add(new Expense(id, d, r.amount, r.category, r.notes, true));
            }
        }
        saveUserExpenses(u);
    }

    /* ----------------------------
       UI Building
       ---------------------------- */
    private void buildUI() {
        frame = new JFrame("Expense Tracker");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1000,700);
        frame.setLocationRelativeTo(null);

        cards = new CardLayout();
        root = new JPanel(cards);

        root.add(buildLoginPanel(), "login");
        root.add(buildMainPanel(), "main");

        frame.setContentPane(root);
        cards.show(root, "login");

        frame.setVisible(true);
    }

    private JPanel buildLoginPanel() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(new EmptyBorder(40, 200, 40, 200));

        JLabel title = new JLabel("Expense Tracker", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(28f));
        p.add(title, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(8,8,8,8);
        g.gridx=0; g.gridy=0; form.add(new JLabel("Username:"), g);
        g.gridx=1; loginUser = new JTextField(16); form.add(loginUser, g);
        g.gridx=0; g.gridy=1; form.add(new JLabel("Password:"), g);
        g.gridx=1; loginPass = new JPasswordField(16); form.add(loginPass, g);
        g.gridx=1; g.gridy=2;
        JButton loginBtn = new JButton("Login");
        JButton signupBtn = new JButton("Create Account");
        JPanel btnp = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        btnp.add(signupBtn); btnp.add(loginBtn);
        form.add(btnp, g);

        p.add(form, BorderLayout.CENTER);

        loginBtn.addActionListener(e -> attemptLogin());
        signupBtn.addActionListener(e -> showSignupDialog());

        return p;
    }

    private void attemptLogin() {
        String u = loginUser.getText().trim();
        String pass = new String(loginPass.getPassword());
        if (u.isEmpty()) { JOptionPane.showMessageDialog(frame, "Enter username"); return; }
        User user = users.get(u);
        if (user != null && user.password.equals(pass)) {
            currentUser = user;
            // load user data
            loadUserData(user);
            showMainForUser();
            return;
        }
        // fallback admin default (if not saved)
        if (u.equals("admin") && pass.equals("admin123")) {
            currentUser = new User("admin", "admin123", true);
            users.put("admin", currentUser);
            saveUsers();
            loadUserData(currentUser);
            showMainForUser();
            return;
        }
        JOptionPane.showMessageDialog(frame, "Invalid credentials");
    }

    private void showSignupDialog() {
        JPanel p = new JPanel(new GridLayout(3,2,6,6));
        JTextField ufield = new JTextField();
        JPasswordField pass = new JPasswordField();
        p.add(new JLabel("Username:")); p.add(ufield);
        p.add(new JLabel("Password:")); p.add(pass);

        int r = JOptionPane.showConfirmDialog(frame, p, "Create Account", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (r == JOptionPane.OK_OPTION) {
            String u = ufield.getText().trim();
            String ps = new String(pass.getPassword());
            if (u.isEmpty() || ps.isEmpty()) { JOptionPane.showMessageDialog(frame, "Both required"); return; }
            if (users.containsKey(u)) { JOptionPane.showMessageDialog(frame, "User exists"); return; }
            User nu = new User(u, ps, false);
            users.put(u, nu);
            saveUsers();
            JOptionPane.showMessageDialog(frame, "Created. You may login now.");
        }
    }

    private JPanel buildMainPanel() {
        JPanel p = new JPanel(new BorderLayout());
        JMenuBar mb = new JMenuBar();
        JMenu file = new JMenu("File");
        JMenuItem logout = new JMenuItem("Logout");
        JMenuItem export = new JMenuItem("Export My Expenses CSV");
        JMenuItem exit = new JMenuItem("Exit");
        file.add(export);
        file.add(logout);
        file.addSeparator();
        file.add(exit);
        mb.add(file);
        frame.setJMenuBar(mb);

        logout.addActionListener(e -> doLogout());
        exit.addActionListener(e -> System.exit(0));
        export.addActionListener(e -> exportUserExpensesCsv());

        JTabbedPane tabs = new JTabbedPane();
        tabs.add("Dashboard", buildDashboardPanel());
        tabs.add("Expenses", buildExpensesPanel());
        tabs.add("Categories", buildCategoryPanel());
        tabs.add("Recurring", buildRecurringPanel());
        if (true) tabs.add("Reports", buildReportsPanel());
        tabs.add("Admin", buildAdminPanel());

        p.add(tabs, BorderLayout.CENTER);
        return p;
    }

    private void showMainForUser() {
        // Rebuild dynamic parts
        refreshDashboardCards();
        refreshExpenseTable();
        refreshCategoryTable();
        refreshRecurringTable();
        cards.show(root, "main");
    }

    private void doLogout() {
        currentUser = null;
        expenses.clear(); recurrings.clear();
        loginUser.setText(""); loginPass.setText("");
        cards.show(root, "login");
    }

    /* ----------------------------
       Dashboard
       ---------------------------- */
    private JPanel buildDashboardPanel() {
        JPanel p = new JPanel(new BorderLayout(10,10));
        p.setBorder(new EmptyBorder(12,12,12,12));

        JPanel topcards = new JPanel(new GridLayout(1,4,12,12));
        lblToday = createCard("Today", "0");
        lblMonth = createCard("This Month", "0");
        lblAllTime = createCard("All Time", "0");
        lblBiggest = createCard("Top Category", "-");

        topcards.add(lblToday); topcards.add(lblMonth); topcards.add(lblAllTime); topcards.add(lblBiggest);

        p.add(topcards, BorderLayout.NORTH);

        // budget alert
        budgetAlertLabel = new JLabel("", SwingConstants.CENTER);
        budgetAlertLabel.setOpaque(true);
        budgetAlertLabel.setBackground(new Color(255, 235, 235));
        budgetAlertLabel.setForeground(new Color(150, 0, 0));
        budgetAlertLabel.setBorder(new EmptyBorder(8,8,8,8));
        p.add(budgetAlertLabel, BorderLayout.SOUTH);

        // center: chart + monthly breakdown
        JPanel center = new JPanel(new GridLayout(1,2,12,12));
        center.add(new LineChartPanel());
        center.add(buildMonthlySummaryPanel());

        p.add(center, BorderLayout.CENTER);
        return p;
    }

    private JLabel createCard(String title, String value) {
        JLabel l = new JLabel("<html><b>" + title + "</b><br/><span style='font-size:18px'>" + value + "</span></html>", SwingConstants.CENTER);
        l.setBorder(new CompoundBorder(new LineBorder(Color.LIGHT_GRAY), new EmptyBorder(12,12,12,12)));
        return l;
    }

    private JPanel buildMonthlySummaryPanel() {
        JPanel panel = new JPanel(new BorderLayout(6,6));
        panel.setBorder(new EmptyBorder(6,6,6,6));
        JLabel h = new JLabel("Monthly Summary");
        h.setFont(h.getFont().deriveFont(16f));
        panel.add(h, BorderLayout.NORTH);

        JTextArea txt = new JTextArea();
        txt.setEditable(false);
        txt.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        updateMonthlySummaryText(txt);

        JButton refresh = new JButton("Refresh Summary");
        refresh.addActionListener(e -> updateMonthlySummaryText(txt));

        panel.add(new JScrollPane(txt), BorderLayout.CENTER);
        panel.add(refresh, BorderLayout.SOUTH);
        return panel;
    }

    private void updateMonthlySummaryText(JTextArea txt) {
        if (currentUser == null) { txt.setText("No user"); return; }
        YearMonth ym = YearMonth.now();
        Map<String, Double> perCat = expenses.stream()
                .filter(ex -> YearMonth.from(ex.date).equals(ym))
                .collect(Collectors.groupingBy(ex -> ex.category, Collectors.summingDouble(ex -> ex.amount)));
        StringBuilder sb = new StringBuilder();
        sb.append("Month: ").append(ym).append("\n\n");
        double total = 0;
        for (Map.Entry<String, Double> e : perCat.entrySet()) {
            sb.append(String.format("%-20s : %.2f\n", e.getKey(), e.getValue()));
            total += e.getValue();
        }
        sb.append("\nTotal this month: ").append(String.format("%.2f", total)).append("\n");
        txt.setText(sb.toString());
    }

    private void refreshDashboardCards() {
        if (currentUser == null) return;
        LocalDate today = LocalDate.now();
        double todaySum = expenses.stream().filter(e -> e.date.equals(today)).mapToDouble(e -> e.amount).sum();
        YearMonth ym = YearMonth.now();
        double monthSum = expenses.stream().filter(e -> YearMonth.from(e.date).equals(ym)).mapToDouble(e -> e.amount).sum();
        double allSum = expenses.stream().mapToDouble(e -> e.amount).sum();
        Map<String, Double> catSum = expenses.stream()
                .filter(e -> YearMonth.from(e.date).equals(ym))
                .collect(Collectors.groupingBy(e -> e.category, Collectors.summingDouble(e -> e.amount)));
        String topCat = "-";
        if (!catSum.isEmpty()) {
            Optional<Map.Entry<String,Double>> m = catSum.entrySet().stream().max(Comparator.comparingDouble(Map.Entry::getValue));
            if (m.isPresent()) topCat = String.format("%s (%.2f)", m.get().getKey(), m.get().getValue());
        }
        lblToday.setText("<html><b>Today</b><br/><span style='font-size:18px'>" + String.format("%.2f", todaySum) + "</span></html>");
        lblMonth.setText("<html><b>This Month</b><br/><span style='font-size:18px'>" + String.format("%.2f", monthSum) + "</span></html>");
        lblAllTime.setText("<html><b>All Time</b><br/><span style='font-size:18px'>" + String.format("%.2f", allSum) + "</span></html>");
        lblBiggest.setText("<html><b>Top Category</b><br/><span style='font-size:14px'>" + topCat + "</span></html>");

        // budget alerts
        StringBuilder alerts = new StringBuilder();
        for (Category c : categories) {
            if (c.monthlyBudget == null) continue;
            double spent = expenses.stream().filter(e -> YearMonth.from(e.date).equals(ym) && e.category.equals(c.name)).mapToDouble(e -> e.amount).sum();
            if (spent > c.monthlyBudget) {
                alerts.append(String.format("Category '%s' exceeded budget %.2f (spent %.2f)\n", c.name, c.monthlyBudget, spent));
            }
        }
        budgetAlertLabel.setText(alerts.length()==0? "" : "<html>" + alerts.toString().replace("\n","<br/>") + "</html>");
    }

    /* ----------------------------
       Expenses Panel
       ---------------------------- */
    private JPanel buildExpensesPanel() {
        JPanel p = new JPanel(new BorderLayout(8,8));
        p.setBorder(new EmptyBorder(8,8,8,8));

        // top add form
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT,8,8));
        JTextField amtField = new JTextField(8);
        JComboBox<String> catCombo = new JComboBox<>();
        JTextField noteField = new JTextField(20);
        JSpinner dateSpinner = new JSpinner(new SpinnerDateModel(new Date(), null, null, Calendar.DAY_OF_MONTH));
        dateSpinner.setEditor(new JSpinner.DateEditor(dateSpinner, "yyyy-MM-dd"));
        JCheckBox recurringBox = new JCheckBox("Recurring");

        top.add(new JLabel("Amount:")); top.add(amtField);
        top.add(new JLabel("Category:")); top.add(catCombo);
        top.add(new JLabel("Date:")); top.add(dateSpinner);
        top.add(new JLabel("Notes:")); top.add(noteField);
        top.add(recurringBox);

        JButton addBtn = new JButton("Add Expense");
        JButton deleteBtn = new JButton("Delete Selected");
        top.add(addBtn); top.add(deleteBtn);

        p.add(top, BorderLayout.NORTH);

        // center table
        expenseTableModel = new DefaultTableModel(new Object[]{"ID","Date","Amount","Category","Notes","Recurring"}, 0) {
            public boolean isCellEditable(int r,int c){ return false; }
        };
        expenseTable = new JTable(expenseTableModel);
        p.add(new JScrollPane(expenseTable), BorderLayout.CENTER);

        // populate category combo when changed
        Runnable refreshCats = () -> {
            catCombo.removeAllItems();
            for (Category c : categories) catCombo.addItem(c.name);
        };
        refreshCats.run();

        addBtn.addActionListener(e -> {
            if (currentUser==null) { JOptionPane.showMessageDialog(frame, "Login first"); return; }
            try {
                double amount = Double.parseDouble(amtField.getText().trim());
                String cat = (String) catCombo.getSelectedItem();
                if (cat==null) { JOptionPane.showMessageDialog(frame,"Select category"); return; }
                String notes = noteField.getText().trim();
                Date d = (Date) dateSpinner.getValue();
                LocalDate ld = Instant.ofEpochMilli(d.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
                String id = "E" + (expenses.size()+1);
                boolean recur = recurringBox.isSelected();
                Expense ex = new Expense(id, ld, amount, cat, notes, recur);
                expenses.add(ex);
                saveUserExpenses(currentUser);
                refreshExpenseTable();
                refreshDashboardCards();
                amtField.setText(""); noteField.setText("");
                JOptionPane.showMessageDialog(frame, "Added");
            } catch (NumberFormatException nfe) {
                JOptionPane.showMessageDialog(frame, "Invalid amount");
            }
        });

        deleteBtn.addActionListener(e -> {
            int r = expenseTable.getSelectedRow();
            if (r==-1) return;
            int mr = expenseTable.convertRowIndexToModel(r);
            String id = (String) expenseTableModel.getValueAt(mr,0);
            int yn = JOptionPane.showConfirmDialog(frame, "Delete expense " + id + "?", "Confirm", JOptionPane.YES_NO_OPTION);
            if (yn==JOptionPane.YES_OPTION) {
                expenses.removeIf(ex -> ex.id.equals(id));
                saveUserExpenses(currentUser);
                refreshExpenseTable();
                refreshDashboardCards();
            }
        });

        // refresh categories on panel show
        p.addComponentListener(new ComponentAdapter() {
            public void componentShown(ComponentEvent e) { refreshCats.run(); }
        });

        return p;
    }

    private void refreshExpenseTable() {
        if (expenseTableModel == null) return;
        expenseTableModel.setRowCount(0);
        expenses.stream().sorted(Comparator.comparing((Expense ex)->ex.date).reversed())
                .forEach(ex -> expenseTableModel.addRow(new Object[]{ex.id, ex.date.format(DATE_FMT), String.format("%.2f",ex.amount), ex.category, ex.notes, ex.recurring}));
    }

    /* ----------------------------
       Categories Panel
       ---------------------------- */
    private JPanel buildCategoryPanel() {
        JPanel p = new JPanel(new BorderLayout(8,8));
        p.setBorder(new EmptyBorder(8,8,8,8));

        // top form
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT,8,8));
        JTextField nameField = new JTextField(12);
        JTextField budgetField = new JTextField(8);
        JButton addBtn = new JButton("Add/Update");
        JButton deleteBtn = new JButton("Delete Selected");
        top.add(new JLabel("Name:")); top.add(nameField);
        top.add(new JLabel("Monthly Budget:")); top.add(budgetField);
        top.add(addBtn); top.add(deleteBtn);
        p.add(top, BorderLayout.NORTH);

        categoryTableModel = new DefaultTableModel(new Object[]{"Category","Budget"},0) {
            public boolean isCellEditable(int r,int c){ return false;}
        };
        categoryTable = new JTable(categoryTableModel);
        p.add(new JScrollPane(categoryTable), BorderLayout.CENTER);

        addBtn.addActionListener(e -> {
            String name = nameField.getText().trim();
            if (name.isEmpty()) { JOptionPane.showMessageDialog(frame, "Name required"); return; }
            Double budget = null;
            if (!budgetField.getText().trim().isEmpty()) {
                try { budget = Double.parseDouble(budgetField.getText().trim()); } catch (Exception ex) { JOptionPane.showMessageDialog(frame,"Invalid budget"); return; }
            }
            // update existing or add
            Optional<Category> oc = categories.stream().filter(c -> c.name.equalsIgnoreCase(name)).findFirst();
            if (oc.isPresent()) {
                oc.get().monthlyBudget = budget;
            } else {
                categories.add(new Category(name, budget));
            }
            saveCategories();
            refreshCategoryTable();
            nameField.setText(""); budgetField.setText("");
            refreshDashboardCards();
        });

        deleteBtn.addActionListener(e -> {
            int r = categoryTable.getSelectedRow(); if (r==-1) return;
            int mr = categoryTable.convertRowIndexToModel(r);
            String name = (String) categoryTableModel.getValueAt(mr, 0);
            int yn = JOptionPane.showConfirmDialog(frame, "Delete category " + name + " ? This will not delete expenses.", "Confirm", JOptionPane.YES_NO_OPTION);
            if (yn==JOptionPane.YES_OPTION) {
                categories.removeIf(c -> c.name.equals(name));
                saveCategories();
                refreshCategoryTable();
            }
        });

        refreshCategoryTable();
        return p;
    }

    private void refreshCategoryTable() {
        if (categoryTableModel==null) return;
        categoryTableModel.setRowCount(0);
        for (Category c : categories) categoryTableModel.addRow(new Object[]{c.name, c.monthlyBudget==null ? "" : String.format("%.2f", c.monthlyBudget)});
    }

    /* ----------------------------
       Recurring Panel
       ---------------------------- */
    private JPanel buildRecurringPanel() {
        JPanel p = new JPanel(new BorderLayout(8,8));
        p.setBorder(new EmptyBorder(8,8,8,8));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT,6,6));
        JTextField dayField = new JTextField(3);
        JTextField amtField = new JTextField(7);
        JComboBox<String> catCombo = new JComboBox<>();
        JTextField notesField = new JTextField(12);
        JButton addBtn = new JButton("Add Recurring");
        JButton deleteBtn = new JButton("Delete Selected");
        top.add(new JLabel("Day:")); top.add(dayField);
        top.add(new JLabel("Amount:")); top.add(amtField);
        top.add(new JLabel("Category:")); top.add(catCombo);
        top.add(new JLabel("Notes:")); top.add(notesField);
        top.add(addBtn); top.add(deleteBtn);
        p.add(top, BorderLayout.NORTH);

        recurringTableModel = new DefaultTableModel(new Object[]{"ID","Day","Amount","Category","Notes"}, 0) {
            public boolean isCellEditable(int r,int c){ return false; }
        };
        recurringTable = new JTable(recurringTableModel);
        p.add(new JScrollPane(recurringTable), BorderLayout.CENTER);

        // fill categories
        Runnable fillCats = () -> { catCombo.removeAllItems(); for (Category c : categories) catCombo.addItem(c.name); };
        fillCats.run();

        addBtn.addActionListener(e -> {
            try {
                int dom = Integer.parseInt(dayField.getText().trim());
                double amt = Double.parseDouble(amtField.getText().trim());
                String cat = (String) catCombo.getSelectedItem();
                String notes = notesField.getText().trim();
                String id = "R" + (recurrings.size()+1);
                Recurring r = new Recurring(id, dom, amt, cat, notes);
                recurrings.add(r);
                saveUserRecurrings(currentUser);
                refreshRecurringTable();
                dayField.setText(""); amtField.setText(""); notesField.setText("");
            } catch (Exception ex) { JOptionPane.showMessageDialog(frame, "Invalid input"); }
        });

        deleteBtn.addActionListener(e -> {
            int r = recurringTable.getSelectedRow(); if (r==-1) return;
            int mr = recurringTable.convertRowIndexToModel(r);
            String id = (String) recurringTableModel.getValueAt(mr,0);
            int yn = JOptionPane.showConfirmDialog(frame, "Delete recurring " + id + "?", "Confirm", JOptionPane.YES_NO_OPTION);
            if (yn==JOptionPane.YES_OPTION) {
                recurrings.removeIf(rr -> rr.id.equals(id));
                saveUserRecurrings(currentUser);
                refreshRecurringTable();
            }
        });

        p.addComponentListener(new ComponentAdapter() {
            public void componentShown(ComponentEvent e) { fillCats.run(); }
        });

        return p;
    }

    private void refreshRecurringTable() {
        if (recurringTableModel==null) return;
        recurringTableModel.setRowCount(0);
        for (Recurring r : recurrings) recurringTableModel.addRow(new Object[]{r.id, r.dayOfMonth, String.format("%.2f", r.amount), r.category, r.notes});
    }

    /* ----------------------------
       Reports Panel (Line Chart)
       ---------------------------- */
    private JPanel buildReportsPanel() {
        JPanel p = new JPanel(new BorderLayout(8,8));
        p.setBorder(new EmptyBorder(8,8,8,8));
        p.add(new JLabel("Spending Trend (Last 12 months)"), BorderLayout.NORTH);
        p.add(new LineChartPanel(), BorderLayout.CENTER);
        return p;
    }

    // Custom panel for drawing a simple line chart using expenses data
    class LineChartPanel extends JPanel {
        LineChartPanel() { setPreferredSize(new Dimension(400,300)); setBackground(Color.WHITE); }
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (currentUser == null) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth(), h = getHeight();
            Insets ins = getInsets();
            int left = ins.left + 50, right = ins.right + 20, top = ins.top + 20, bottom = ins.bottom + 40;
            int gw = w - left - right, gh = h - top - bottom;
            g2.setColor(Color.LIGHT_GRAY);
            g2.fillRect(left, top, gw, gh);

            // compute monthly totals for last 12 months
            YearMonth now = YearMonth.now();
            double[] vals = new double[12];
            double max = 1;
            for (int i=0;i<12;i++) {
                YearMonth ym = now.minusMonths(11 - i);
                double sum = expenses.stream().filter(ex -> YearMonth.from(ex.date).equals(ym)).mapToDouble(ex -> ex.amount).sum();
                vals[i] = sum;
                if (sum > max) max = sum;
            }

            // axes
            g2.setColor(Color.BLACK);
            g2.drawLine(left, top+gh, left+gw, top+gh); // x axis
            g2.drawLine(left, top, left, top+gh); // y axis

            // draw lines
            int n = vals.length;
            int prevX = -1, prevY = -1;
            for (int i=0;i<n;i++) {
                int x = left + (int) ((i + 0.5) * (double)gw / n);
                int y = top + gh - (int) (vals[i] / max * (gh - 10));
                g2.setColor(Color.BLUE);
                g2.fill(new Ellipse2D.Double(x-4, y-4, 8, 8));
                if (prevX!=-1) {
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawLine(prevX, prevY, x, y);
                }
                prevX = x; prevY = y;
                // label month
                YearMonth ym = now.minusMonths(11 - i);
                String mlabel = ym.getMonth().name().substring(0,3);
                g2.setColor(Color.BLACK);
                g2.setFont(g2.getFont().deriveFont(10f));
                g2.drawString(mlabel, x-12, top+gh+15);
            }

            // left axis labels
            for (int i=0;i<=4;i++) {
                double v = max * i / 4;
                int y = top + gh - (int)(v / max * (gh-10));
                g2.setColor(Color.DARK_GRAY);
                g2.drawString(String.format("%.0f", v), 5 + 5, y+4);
                g2.setColor(new Color(200,200,200));
                g2.drawLine(left, y, left+gw, y);
            }

            g2.dispose();
        }
    }

    /* ----------------------------
       Admin Panel
       ---------------------------- */
    private JPanel buildAdminPanel() {
        JPanel p = new JPanel(new BorderLayout(8,8));
        p.setBorder(new EmptyBorder(8,8,8,8));

        // top controls
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT,6,6));
        JButton refreshUsersBtn = new JButton("Refresh Users");
        JButton createUserBtn = new JButton("Create User");
        JButton resetPassBtn = new JButton("Reset Selected Pass");
        top.add(refreshUsersBtn); top.add(createUserBtn); top.add(resetPassBtn);
        p.add(top, BorderLayout.NORTH);

        DefaultTableModel usersModel = new DefaultTableModel(new Object[]{"Username","IsAdmin"},0) {
            public boolean isCellEditable(int r,int c){ return false; }
        };
        JTable usersTable = new JTable(usersModel);
        p.add(new JScrollPane(usersTable), BorderLayout.CENTER);

        // load users
        Runnable reloadUsersTable = () -> {
            usersModel.setRowCount(0);
            users.values().stream().sorted(Comparator.comparing(u->u.username)).forEach(u -> usersModel.addRow(new Object[]{u.username, u.isAdmin}));
        };
        reloadUsersTable.run();

        refreshUsersBtn.addActionListener(e -> reloadUsersTable.run());

        createUserBtn.addActionListener(e -> {
            JPanel formin = new JPanel(new GridLayout(3,2,6,6));
            JTextField u = new JTextField();
            JPasswordField pfield = new JPasswordField();
            JCheckBox isAdmin = new JCheckBox("Admin");
            formin.add(new JLabel("Username:")); formin.add(u);
            formin.add(new JLabel("Password:")); formin.add(pfield);
            formin.add(isAdmin); formin.add(new JLabel());
            int r = JOptionPane.showConfirmDialog(frame, formin, "Create User", JOptionPane.OK_CANCEL_OPTION);
            if (r==JOptionPane.OK_OPTION) {
                String un = u.getText().trim();
                String pw = new String(pfield.getPassword());
                boolean a = isAdmin.isSelected();
                if (un.isEmpty() || pw.isEmpty()) { JOptionPane.showMessageDialog(frame, "Enter both"); return; }
                if (users.containsKey(un)) { JOptionPane.showMessageDialog(frame, "User exists"); return; }
                users.put(un, new User(un, pw, a));
                saveUsers();
                reloadUsersTable.run();
            }
        });

        resetPassBtn.addActionListener(e -> {
            int r = usersTable.getSelectedRow(); if (r==-1) return;
            int mr = usersTable.convertRowIndexToModel(r);
            String uname = (String) usersModel.getValueAt(mr, 0);
            String npw = JOptionPane.showInputDialog(frame, "Enter new password for " + uname);
            if (npw==null) return;
            User u = users.get(uname);
            if (u!=null) {
                u.password = npw;
                saveUsers();
                JOptionPane.showMessageDialog(frame, "Password updated.");
            }
        });

        return p;
    }

    /* ----------------------------
       Export CSV & utilities
       ---------------------------- */
    private void exportUserExpensesCsv() {
        if (currentUser==null) { JOptionPane.showMessageDialog(frame, "Login first"); return; }
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("expenses_" + currentUser.username + ".csv"));
        if (fc.showSaveDialog(frame) == JFileChooser.APPROVE_OPTION) {
            Path out = fc.getSelectedFile().toPath();
            try {
                List<String> lines = new ArrayList<>();
                lines.add("id,date,amount,category,notes,recurring");
                for (Expense ex : expenses) {
                    lines.add(splitSafe(ex.id) + "," + ex.date.format(DATE_FMT) + "," + ex.amount + "," + splitSafe(ex.category) + "," + splitSafe(ex.notes) + "," + ex.recurring);
                }
                Files.write(out, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                JOptionPane.showMessageDialog(frame, "Exported to " + out.toString());
            } catch (Exception e) { JOptionPane.showMessageDialog(frame, "Export failed: " + e.getMessage()); }
        }
    }

    private static String splitSafe(String s) {
        return s==null ? "" : "\"" + s.replace("\"","\"\"") + "\"";
    }

    /* ----------------------------
       Helpers: reload UI state after login
       ---------------------------- */
    private void refreshRecurringTableAndSave() {
        refreshRecurringTable();
        if (currentUser!=null) saveUserRecurrings(currentUser);
    }

    /* ----------------------------
       Main
       ---------------------------- */
    public static void main(String[] args) {
        // set look & feel
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception e) {}
        new ExpenseTracker();
    }
}
