
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.*;
import java.time.*;
import java.util.HashSet;
import java.util.Set;

public class MedStock extends JFrame {

    private static final String DB_URL = "jdbc:sqlite:medstock.db";

    private Connection con;

    private JTable medicineTable, reminderTable, appointmentTable;
    private DefaultTableModel medicineModel, reminderModel, appointmentModel;

    private JTextArea alertArea;
    private javax.swing.Timer reminderTimer;

    private final Set<String> notifiedToday = new HashSet<>();

    public MedStock() {
        setTitle("Health Management System");
        setSize(1050, 700);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        if (!connectDatabase()) {
            JOptionPane.showMessageDialog(
                    this, "Database connection failed. Check SQLite JDBC driver."
            );
            return;
        }

        createTables();
        insertSampleDoctors();
        buildGUI();

        loadMedicines();
        loadReminders();
        loadAppointments();
        checkAlerts();
        checkMedicineReminders();

        reminderTimer = new javax.swing.Timer(30000, e -> {
            loadReminders();
            loadAppointments();
            checkAlerts();
            checkMedicineReminders();
        });

        reminderTimer.start();

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                if (reminderTimer != null) {
                    reminderTimer.stop();
                }
                try {
                    if (con != null && !con.isClosed()) {
                        con.close();
                    }
                } catch (SQLException ex) {
                    ex.printStackTrace();
                }
            }
        });
    }

    // DATABASE CONNECTION

    private boolean connectDatabase() {
        try {
            Class.forName("org.sqlite.JDBC");
            con = DriverManager.getConnection(DB_URL);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    private void createTables() {
        String medicineSQL =
                "CREATE TABLE IF NOT EXISTS medicines (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "name TEXT NOT NULL," +
                        "quantity INTEGER NOT NULL," +
                        "expiry TEXT NOT NULL," +
                        "reminder TEXT)";

        String doctorSQL =
                "CREATE TABLE IF NOT EXISTS doctors (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "name TEXT NOT NULL," +
                        "specialization TEXT NOT NULL)";

        String appointmentSQL =
                "CREATE TABLE IF NOT EXISTS appointments (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                        "patient TEXT NOT NULL," +
                        "doctor_id INTEGER NOT NULL," +
                        "date TEXT NOT NULL," +
                        "time TEXT NOT NULL," +
                        "status TEXT NOT NULL DEFAULT 'Booked')";

        try (Statement st = con.createStatement()) {
            st.execute(medicineSQL);
            st.execute(doctorSQL);
            st.execute(appointmentSQL);
        } catch (SQLException e) {
            showError(e);
        }
    }

    private void insertSampleDoctors() {
        String sql = "INSERT INTO doctors(name, specialization) " +
                "SELECT ?, ? WHERE NOT EXISTS " +
                "(SELECT 1 FROM doctors WHERE name=? AND specialization=?)";

        String[][] doctors = {
                {"Dr. Arun", "General Physician"},
                {"Dr. Priya", "Dermatologist"},
                {"Dr. Rahul", "Cardiologist"},
                {"Dr. Anjali", "Pediatrician"}
        };

        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (String[] d : doctors) {
                ps.setString(1, d[0]);
                ps.setString(2, d[1]);
                ps.setString(3, d[0]);
                ps.setString(4, d[1]);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            showError(e);
        }
    }

    // GUI

    private void buildGUI() {
        JTabbedPane tabs = new JTabbedPane();

        tabs.addTab("Medicine Inventory", createMedicinePanel());
        tabs.addTab("Alerts", createAlertPanel());
        tabs.addTab("Medicine Reminders", createReminderPanel());
        tabs.addTab("Doctor Consultation", createAppointmentPanel());

        add(tabs);
    }

    private JPanel createMedicinePanel() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));

        medicineModel = new DefaultTableModel(
                new String[]{"ID", "Medicine Name", "Quantity",
                        "Expiry Date", "Reminder"}, 0
        ) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };

        medicineTable = new JTable(medicineModel);
        panel.add(new JScrollPane(medicineTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel();

        JButton add = new JButton("Add Medicine");
        JButton update = new JButton("Update Medicine");
        JButton delete = new JButton("Delete Medicine");
        JButton refresh = new JButton("Refresh");

        add.addActionListener(e -> addMedicine());
        update.addActionListener(e -> updateMedicine());
        delete.addActionListener(e -> deleteMedicine());
        refresh.addActionListener(e -> loadMedicines());

        buttons.add(add);
        buttons.add(update);
        buttons.add(delete);
        buttons.add(refresh);

        panel.add(buttons, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel createAlertPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        alertArea = new JTextArea();
        alertArea.setEditable(false);
        alertArea.setFont(new Font("Arial", Font.PLAIN, 15));

        JButton refresh = new JButton("Refresh Alerts");
        refresh.addActionListener(e -> checkAlerts());

        panel.add(new JScrollPane(alertArea), BorderLayout.CENTER);
        panel.add(refresh, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel createReminderPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        reminderModel = new DefaultTableModel(
                new String[]{"Medicine ID", "Medicine Name", "Reminder Time"}, 0
        );

        reminderTable = new JTable(reminderModel);

        JButton add = new JButton("Set Reminder");
        JButton refresh = new JButton("Refresh");

        add.addActionListener(e -> setReminder());
        refresh.addActionListener(e -> loadReminders());

        JPanel buttons = new JPanel();
        buttons.add(add);
        buttons.add(refresh);

        panel.add(new JScrollPane(reminderTable), BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel createAppointmentPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        appointmentModel = new DefaultTableModel(
                new String[]{"ID", "Patient", "Doctor", "Specialization",
                        "Date", "Time", "Status"}, 0
        ) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };

        appointmentTable = new JTable(appointmentModel);

        JButton book = new JButton("Book Appointment");
        JButton cancel = new JButton("Cancel Appointment");
        JButton refresh = new JButton("Refresh");

        book.addActionListener(e -> bookAppointment());
        cancel.addActionListener(e -> cancelAppointment());
        refresh.addActionListener(e -> loadAppointments());

        JPanel buttons = new JPanel();
        buttons.add(book);
        buttons.add(cancel);
        buttons.add(refresh);

        panel.add(new JScrollPane(appointmentTable), BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);

        return panel;
    }

    // MEDICINE MANAGEMENT

    private void addMedicine() {
        JTextField name = new JTextField();
        JTextField quantity = new JTextField();
        JTextField expiry = new JTextField();
        JTextField reminder = new JTextField();

        Object[] fields = {
                "Medicine Name:", name,
                "Quantity:", quantity,
                "Expiry Date (yyyy-MM-dd):", expiry,
                "Reminder Time (HH:mm, optional):", reminder
        };

        int result = JOptionPane.showConfirmDialog(
                this, fields, "Add Medicine",
                JOptionPane.OK_CANCEL_OPTION
        );

        if (result != JOptionPane.OK_OPTION) return;

        try {
            String n = name.getText().trim();
            int q = Integer.parseInt(quantity.getText().trim());
            String exp = expiry.getText().trim();
            String time = reminder.getText().trim();

            if (n.isEmpty() || q < 0) {
                throw new IllegalArgumentException();
            }

            LocalDate.parse(exp);

            if (!time.isEmpty()) {
                LocalTime.parse(time);
            }

            String sql = "INSERT INTO medicines(name,quantity,expiry,reminder) " +
                    "VALUES(?,?,?,?)";

            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, n);
                ps.setInt(2, q);
                ps.setString(3, exp);
                ps.setString(4, time);
                ps.executeUpdate();
            }

            loadMedicines();
            loadReminders();
            checkAlerts();

            JOptionPane.showMessageDialog(this, "Medicine added successfully!");

        } catch (Exception e) {
            JOptionPane.showMessageDialog(
                    this, "Enter valid details. Use yyyy-MM-dd for expiry and HH:mm for reminder."
            );
        }
    }

    private void updateMedicine() {
        int row = medicineTable.getSelectedRow();

        if (row == -1) {
            JOptionPane.showMessageDialog(this, "Select a medicine first.");
            return;
        }

        int id = (int) medicineModel.getValueAt(row, 0);

        JTextField name = new JTextField(
                medicineModel.getValueAt(row, 1).toString());
        JTextField quantity = new JTextField(
                medicineModel.getValueAt(row, 2).toString());
        JTextField expiry = new JTextField(
                medicineModel.getValueAt(row, 3).toString());
        JTextField reminder = new JTextField(
                medicineModel.getValueAt(row, 4) == null ? "" :
                        medicineModel.getValueAt(row, 4).toString());

        Object[] fields = {
                "Medicine Name:", name,
                "Quantity:", quantity,
                "Expiry Date (yyyy-MM-dd):", expiry,
                "Reminder Time (HH:mm):", reminder
        };

        int result = JOptionPane.showConfirmDialog(
                this, fields, "Update Medicine",
                JOptionPane.OK_CANCEL_OPTION
        );

        if (result != JOptionPane.OK_OPTION) return;

        try {
            String n = name.getText().trim();
            int q = Integer.parseInt(quantity.getText().trim());
            String exp = expiry.getText().trim();
            String time = reminder.getText().trim();

            if (n.isEmpty() || q < 0) {
                throw new IllegalArgumentException();
            }

            LocalDate.parse(exp);

            if (!time.isEmpty()) {
                LocalTime.parse(time);
            }

            String sql = "UPDATE medicines SET name=?,quantity=?,expiry=?," +
                    "reminder=? WHERE id=?";

            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, n);
                ps.setInt(2, q);
                ps.setString(3, exp);
                ps.setString(4, time);
                ps.setInt(5, id);
                ps.executeUpdate();
            }

            loadMedicines();
            loadReminders();
            checkAlerts();

            JOptionPane.showMessageDialog(this, "Medicine updated!");

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Invalid medicine details.");
        }
    }

    private void deleteMedicine() {
        int row = medicineTable.getSelectedRow();

        if (row == -1) {
            JOptionPane.showMessageDialog(this, "Select a medicine first.");
            return;
        }

        int id = (int) medicineModel.getValueAt(row, 0);

        int confirm = JOptionPane.showConfirmDialog(
                this, "Delete this medicine?", "Confirm",
                JOptionPane.YES_NO_OPTION
        );

        if (confirm != JOptionPane.YES_OPTION) return;

        try (PreparedStatement ps =
                     con.prepareStatement("DELETE FROM medicines WHERE id=?")) {

            ps.setInt(1, id);
            ps.executeUpdate();

            loadMedicines();
            loadReminders();
            checkAlerts();

            JOptionPane.showMessageDialog(this, "Medicine deleted!");

        } catch (SQLException e) {
            showError(e);
        }
    }

    private void loadMedicines() {
        if (medicineModel == null) return;

        medicineModel.setRowCount(0);

        String sql = "SELECT * FROM medicines ORDER BY id";

        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                medicineModel.addRow(new Object[]{
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getInt("quantity"),
                        rs.getString("expiry"),
                        rs.getString("reminder")
                });
            }

        } catch (SQLException e) {
            showError(e);
        }
    }

    // AUTOMATIC ALERTS

    private void checkAlerts() {
        if (alertArea == null) return;

        StringBuilder alerts = new StringBuilder();
        LocalDate today = LocalDate.now();

        String sql = "SELECT * FROM medicines ORDER BY id";

        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                String name = rs.getString("name");
                int quantity = rs.getInt("quantity");
                LocalDate expiry = LocalDate.parse(rs.getString("expiry"));

                if (quantity <= 5) {
                    alerts.append("LOW STOCK: ")
                            .append(name)
                            .append(" - Only ")
                            .append(quantity)
                            .append(" left.\n");
                }

                if (expiry.isBefore(today)) {
                    alerts.append("EXPIRED: ")
                            .append(name)
                            .append(" - Expired on ")
                            .append(expiry)
                            .append(".\n");
                } else if (!expiry.isAfter(today.plusDays(30))) {
                    alerts.append("EXPIRY WARNING: ")
                            .append(name)
                            .append(" - Expires on ")
                            .append(expiry)
                            .append(".\n");
                }
            }

            if (alerts.length() == 0) {
                alerts.append("No current stock or expiry alerts.");
            }

            alertArea.setText(alerts.toString());

        } catch (Exception e) {
            showError(e);
        }
    }

    // MEDICINE REMINDERS

    private void setReminder() {
        int row = medicineTable.getSelectedRow();

        if (row == -1) {
            JOptionPane.showMessageDialog(
                    this, "Select a medicine from the inventory first."
            );
            return;
        }

        int id = (int) medicineModel.getValueAt(row, 0);
        String name = medicineModel.getValueAt(row, 1).toString();

        String time = JOptionPane.showInputDialog(
                this, "Enter reminder time (HH:mm) for " + name
        );

        if (time == null) return;

        try {
            time = time.trim();
            LocalTime.parse(time);

            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE medicines SET reminder=? WHERE id=?")) {

                ps.setString(1, time);
                ps.setInt(2, id);
                ps.executeUpdate();
            }

            notifiedToday.removeIf(key -> key.contains("_" + id + "_"));

            loadMedicines();
            loadReminders();

            JOptionPane.showMessageDialog(this, "Reminder saved!");

        } catch (Exception e) {
            JOptionPane.showMessageDialog(
                    this, "Invalid time. Enter time like 09:30 or 18:45."
            );
        }
    }

    private void loadReminders() {
        if (reminderModel == null) return;

        reminderModel.setRowCount(0);

        String sql = "SELECT id,name,reminder FROM medicines " +
                "WHERE reminder IS NOT NULL AND reminder<>'' ORDER BY id";

        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                reminderModel.addRow(new Object[]{
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getString("reminder")
                });
            }

        } catch (SQLException e) {
            showError(e);
        }
    }

    private void checkMedicineReminders() {
        LocalTime now = LocalTime.now();
        String sql = "SELECT id,name,reminder FROM medicines " +
                "WHERE reminder IS NOT NULL AND reminder<>''";

        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                int id = rs.getInt("id");
                String name = rs.getString("name");
                String time = rs.getString("reminder");

                try {
                    LocalTime reminderTime = LocalTime.parse(time);

                    if (reminderTime.getHour() == now.getHour()
                            && reminderTime.getMinute() == now.getMinute()) {

                        String key = LocalDate.now() + "_" + id + "_" + time;

                        if (notifiedToday.add(key)) {
                            String medicineName = name;

                            SwingUtilities.invokeLater(() ->
                                    JOptionPane.showMessageDialog(
                                            this,
                                            "Reminder: Check your medicine schedule for "
                                                    + medicineName,
                                            "Medicine Reminder",
                                            JOptionPane.INFORMATION_MESSAGE
                                    )
                            );
                        }
                    }
                } catch (Exception ignored) {
                    // Ignore invalid reminder records.
                }
            }

        } catch (SQLException e) {
            showError(e);
        }
    }

    // DOCTOR CONSULTATION

    private void bookAppointment() {
        JTextField patient = new JTextField();
        JComboBox<String> doctorBox = new JComboBox<>();

        String doctorSQL =
                "SELECT id,name,specialization FROM doctors ORDER BY id";

        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(doctorSQL)) {

            while (rs.next()) {
                doctorBox.addItem(
                        rs.getInt("id") + " - " +
                                rs.getString("name") + " (" +
                                rs.getString("specialization") + ")"
                );
            }

        } catch (SQLException e) {
            showError(e);
            return;
        }

        JTextField date = new JTextField();
        JTextField time = new JTextField();

        Object[] fields = {
                "Patient Name:", patient,
                "Select Doctor:", doctorBox,
                "Appointment Date (yyyy-MM-dd):", date,
                "Appointment Time (HH:mm):", time
        };

        int result = JOptionPane.showConfirmDialog(
                this, fields, "Book Appointment",
                JOptionPane.OK_CANCEL_OPTION
        );

        if (result != JOptionPane.OK_OPTION) return;

        try {
            String patientName = patient.getText().trim();

            if (patientName.isEmpty() || doctorBox.getSelectedItem() == null) {
                throw new IllegalArgumentException();
            }

            int doctorId = Integer.parseInt(
                    doctorBox.getSelectedItem().toString().split(" - ")[0]
            );

            LocalDate appointmentDate = LocalDate.parse(date.getText().trim());
            LocalTime appointmentTime = LocalTime.parse(time.getText().trim());

            if (appointmentDate.isBefore(LocalDate.now())) {
                JOptionPane.showMessageDialog(
                        this, "Appointment date cannot be in the past."
                );
                return;
            }

            String sql = "INSERT INTO appointments" +
                    "(patient,doctor_id,date,time,status) VALUES(?,?,?,?,?)";

            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setString(1, patientName);
                ps.setInt(2, doctorId);
                ps.setString(3, appointmentDate.toString());
                ps.setString(4, appointmentTime.toString());
                ps.setString(5, "Booked");
                ps.executeUpdate();
            }

            loadAppointments();

            JOptionPane.showMessageDialog(
                    this, "Appointment booked successfully!"
            );

        } catch (Exception e) {
            JOptionPane.showMessageDialog(
                    this, "Enter valid details. Date: yyyy-MM-dd, Time: HH:mm."
            );
        }
    }

    private void loadAppointments() {
        if (appointmentModel == null) return;

        appointmentModel.setRowCount(0);

        String sql =
                "SELECT a.id,a.patient,d.name,d.specialization," +
                        "a.date,a.time,a.status " +
                        "FROM appointments a " +
                        "JOIN doctors d ON a.doctor_id=d.id " +
                        "ORDER BY a.date,a.time";

        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {

            while (rs.next()) {
                appointmentModel.addRow(new Object[]{
                        rs.getInt("id"),
                        rs.getString("patient"),
                        rs.getString("name"),
                        rs.getString("specialization"),
                        rs.getString("date"),
                        rs.getString("time"),
                        rs.getString("status")
                });
            }

        } catch (SQLException e) {
            showError(e);
        }
    }

    private void cancelAppointment() {
        int row = appointmentTable.getSelectedRow();

        if (row == -1) {
            JOptionPane.showMessageDialog(
                    this, "Select an appointment first."
            );
            return;
        }

        int id = (int) appointmentModel.getValueAt(row, 0);
        String status = appointmentModel.getValueAt(row, 6).toString();

        if (!status.equals("Booked")) {
            JOptionPane.showMessageDialog(
                    this, "This appointment is already cancelled."
            );
            return;
        }

        int confirm = JOptionPane.showConfirmDialog(
                this, "Cancel this appointment?", "Confirm",
                JOptionPane.YES_NO_OPTION
        );

        if (confirm != JOptionPane.YES_OPTION) return;

        try (PreparedStatement ps = con.prepareStatement(
                "UPDATE appointments SET status='Cancelled' WHERE id=?")) {

            ps.setInt(1, id);
            ps.executeUpdate();

            loadAppointments();

            JOptionPane.showMessageDialog(
                    this, "Appointment cancelled successfully!"
            );

        } catch (SQLException e) {
            showError(e);
        }
    }

    // ERROR HANDLING

    private void showError(Exception e) {
        e.printStackTrace();

        JOptionPane.showMessageDialog(
                this,
                "An error occurred: " + e.getMessage(),
                "Database Error",
                JOptionPane.ERROR_MESSAGE
        );
    }

    // MAIN METHOD

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            MedStock app = new MedStock();

            if (app.con != null) {
                app.setVisible(true);
            }
        });
    }
}
