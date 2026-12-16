import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.charset.Charset;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.table.AbstractTableModel;

/** UI 6: Swing + JDBC, база ebookshop и таблица dbo.books от UI 5. */
public final class SampleCoursework {
    static final String SELECT_SQL = "SELECT id, title, author, price, qty FROM dbo.books ORDER BY id";
    static final String INSERT_SQL = "INSERT INTO dbo.books (id, title, author, price, qty) VALUES (?, ?, ?, ?, ?)";
    static final String DELETE_SQL = "DELETE FROM dbo.books WHERE id = ?";

    private final BookStore store;
    private final Messages messages;
    final BookTableModel model = new BookTableModel();
    final JTable table = new JTable(model);
    final JLabel status = new JLabel("Изберете Data > Refresh table, за да заредите книгите.");
    final JPanel contentPane = new JPanel(new BorderLayout(0, 12));
    final JMenuBar menuBar = new JMenuBar();
    private final List<JMenuItem> dataItems = new ArrayList<>();
    private JFrame frame;
    private JDialog createWindow;
    private BookForm form;
    private JButton insertButton;
    private JButton cancelButton;
    boolean busy;

    /** Конструкторът не отваря връзка и може да се проверява без SQL Server. */
    SampleCoursework(BookStore store, Messages messages) {
        this.store = store;
        this.messages = messages;
        createMenuBar();
        createContentPane();
    }

    private void createMenuBar() {
        JMenu file = new JMenu("File");
        file.setMnemonic(KeyEvent.VK_F);
        JMenuItem exit = new JMenuItem("Exit", KeyEvent.VK_X);
        exit.addActionListener(event -> requestExit());
        file.add(exit);
        menuBar.add(file);

        JMenu data = new JMenu("Data");
        data.setMnemonic(KeyEvent.VK_D);
        addDataItem(data, "Create new", KeyEvent.VK_N, this::createNew);
        addDataItem(data, "Delete row", KeyEvent.VK_D, this::deleteRow);
        addDataItem(data, "Refresh table", KeyEvent.VK_R, this::refreshTable);
        menuBar.add(data);
    }

    private void addDataItem(JMenu menu, String title, int key, Runnable action) {
        JMenuItem item = new JMenuItem(title, key);
        item.addActionListener(event -> action.run());
        menu.add(item);
        dataItems.add(item);
    }

    private void createContentPane() {
        contentPane.setBorder(BorderFactory.createEmptyBorder(18, 20, 14, 20));
        JPanel header = new JPanel(new BorderLayout(0, 5));
        JLabel title = new JLabel("Книжарница | ebookshop");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
        header.add(title, BorderLayout.NORTH);
        header.add(new JLabel("UI 6 - преглед, добавяне и изтриване на книги"), BorderLayout.SOUTH);
        contentPane.add(header, BorderLayout.NORTH);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(28);
        table.getTableHeader().setReorderingAllowed(false);
        table.setPreferredScrollableViewportSize(new Dimension(780, 330));
        table.getColumnModel().getColumn(0).setPreferredWidth(65);
        table.getColumnModel().getColumn(1).setPreferredWidth(260);
        table.getColumnModel().getColumn(2).setPreferredWidth(190);
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setColumnHeaderView(table.getTableHeader());
        contentPane.add(scrollPane, BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        status.setForeground(new Color(65, 75, 90));
        contentPane.add(status, BorderLayout.SOUTH);
    }

    void refreshTable() {
        refreshTable("");
    }

    private void refreshTable(String resultMessage) {
        runDatabaseTask("Зареждане на книгите...", store::selectAll, books -> {
            model.replace(books);
            status.setText(resultMessage + "Заредени книги: " + books.size() + ".");
        }, resultMessage + "Обновяването не успя. Показаните данни може да са остарели.");
    }

    private void createNew() {
        if (createWindow != null) {
            createWindow.toFront();
            return;
        }
        form = new BookForm();
        createWindow = new JDialog(frame, "Create new", false);
        createWindow.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        insertButton = new JButton("Вмъкни");
        cancelButton = new JButton("Отказ");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(cancelButton);
        buttons.add(insertButton);
        JPanel page = new JPanel(new BorderLayout(0, 12));
        page.setBorder(BorderFactory.createEmptyBorder(18, 20, 16, 20));
        page.add(form, BorderLayout.CENTER);
        page.add(buttons, BorderLayout.SOUTH);
        createWindow.setContentPane(page);
        createWindow.getRootPane().setDefaultButton(insertButton);
        cancelButton.addActionListener(event -> closeCreateWindow());
        insertButton.addActionListener(event -> {
            try {
                Book book = form.readBook();
                runDatabaseTask("Добавяне на книга...", () -> store.insert(book), count -> {
                    if (count != 1) {
                        messages.error(contentPane, "Не е добавен запис. Обновете таблицата и проверете базата.");
                        return;
                    }
                    closeCreateWindow();
                    refreshTable("Книгата е добавена. ");
                }, "Добавянето не е потвърдено. Обновете таблицата преди повторен опит.");
            } catch (IllegalArgumentException ex) {
                messages.error(form, ex.getMessage());
            }
        });
        createWindow.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { closeCreateWindow(); }
            @Override public void windowClosed(WindowEvent event) {
                createWindow = null;
                form = null;
                insertButton = null;
                cancelButton = null;
            }
        });
        createWindow.pack();
        createWindow.setMinimumSize(createWindow.getSize());
        createWindow.setLocationRelativeTo(frame);
        createWindow.setVisible(true);
    }

    private void closeCreateWindow() {
        if (busy) {
            messages.error(contentPane, "Изчакайте текущата операция да приключи.");
        } else if (createWindow != null) {
            createWindow.dispose();
        }
    }

    void deleteRow() {
        final int id;
        try {
            id = selectedBookId(table);
        } catch (IllegalArgumentException ex) {
            messages.error(contentPane, ex.getMessage());
            return;
        }
        if (!messages.confirm(contentPane, "Да бъде ли изтрита книгата с ID " + id + "?\nТази операция не може да се отмени от приложението.")) {
            return;
        }
        runDatabaseTask("Изтриване на книга...", () -> store.delete(id), count -> {
            refreshTable(count == 1 ? "Книгата е изтрита. " : "Записът вече не съществува. ");
        }, "Изтриването не е потвърдено. Обновете таблицата преди повторен опит.");
    }

    /** Видимият ред може да е сортиран; ID винаги идва от съответния ред в модела. */
    static int selectedBookId(JTable table) {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            throw new IllegalArgumentException("Първо изберете ред от таблицата.");
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        return ((Number) table.getModel().getValueAt(modelRow, 0)).intValue();
    }

    private void requestExit() {
        if (busy) {
            messages.error(contentPane, "Изчакайте текущата операция да приключи преди изход.");
        } else if (frame != null) {
            frame.dispose();
        }
    }

    /** JDBC не блокира Event Dispatch Thread. Swing компонентите се променят само на EDT. */
    private <T> void runDatabaseTask(String label, Callable<T> operation,
                                    Consumer<T> success, String failureContext) {
        if (busy) { return; }
        setBusy(true);
        status.setText(label);
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return operation.call(); }
            @Override protected void done() {
                setBusy(false);
                try {
                    success.accept(get());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    status.setText(failureContext);
                    messages.error(contentPane, "Операцията беше прекъсната. Обновете таблицата.");
                } catch (ExecutionException ex) {
                    status.setText(failureContext);
                    messages.error(contentPane, failureContext + "\n" + friendlyError(ex.getCause()));
                }
            }
        }.execute();
    }

    private void setBusy(boolean value) {
        busy = value;
        for (JMenuItem item : dataItems) { item.setEnabled(!value); }
        table.setEnabled(!value);
        contentPane.setCursor(Cursor.getPredefinedCursor(value ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
        if (form != null) { form.setFieldsEnabled(!value); }
        if (insertButton != null) { insertButton.setEnabled(!value); }
        if (cancelButton != null) { cancelButton.setEnabled(!value); }
    }

    static String friendlyError(Throwable error) {
        if (error instanceof SQLException) {
            SQLException sql = (SQLException) error;
            if (sql.getErrorCode() == 2601 || sql.getErrorCode() == 2627) {
                return "Вече има книга с това ID. Изберете друго положително цяло ID.";
            }
            if (sql.getErrorCode() == 18456) {
                return "SQL Server отказа входа. Проверете своя потребител и парола.";
            }
            if (sql.getErrorCode() == 208) {
                return "Таблицата dbo.books липсва. Подгответе ebookshop чрез SQL скрипта.";
            }
            return "Грешка при достъп до SQL Server. Проверете връзката, правата и сертификата."
                    + " Код: " + sql.getErrorCode() + ", SQLState: " + sql.getSQLState() + ".";
        }
        return "Операцията не успя. Обновете таблицата и проверете настройките.";
    }

    static Book validateBook(String idText, String titleText, String authorText, String priceText, String qtyText) {
        int id = parseInteger(idText, "ID", 1);
        String title = optionalText(titleText, "Title");
        String author = optionalText(authorText, "Author");
        String priceValue = priceText.trim();
        Double price = null;
        if (!priceValue.isEmpty()) {
            if (!priceValue.matches("[+]?[0-9]+([.,][0-9]+)?")) {
                throw new IllegalArgumentException("Price трябва да е неотрицателно число, например 12,50 или 12.50.");
            }
            price = Double.valueOf(priceValue.replace(',', '.'));
            if (!Double.isFinite(price)) {
                throw new IllegalArgumentException("Price е извън допустимия числов диапазон.");
            }
        }
        Integer qty = qtyText.trim().isEmpty() ? null : parseInteger(qtyText, "Qty", 0);
        return new Book(id, title, author, price, qty);
    }

    private static int parseInteger(String text, String label, int minimum) {
        try {
            if (!text.trim().matches("[+]?[0-9]+")) { throw new NumberFormatException(); }
            int value = Integer.parseInt(text.trim());
            if (value < minimum) { throw new NumberFormatException(); }
            return value;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(label + " трябва да е цяло число от " + minimum + " до 2147483647.");
        }
    }

    private static String optionalText(String text, String label) {
        String value = text.trim();
        if (value.isEmpty()) { return null; }
        if (value.length() > 50 || !Charset.forName("windows-1251").newEncoder().canEncode(value)) {
            throw new IllegalArgumentException(label + " допуска до 50 символа на кирилица/латиница (Windows-1251), без емоджи.");
        }
        return value;
    }

    static final class Book implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        final int id;
        final String title;
        final String author;
        final Double price;
        final Integer qty;
        Book(int id, String title, String author, Double price, Integer qty) {
            this.id = id; this.title = title; this.author = author; this.price = price; this.qty = qty;
        }
    }

    interface BookStore {
        List<Book> selectAll() throws SQLException;
        int insert(Book book) throws SQLException;
        int delete(int id) throws SQLException;
    }

    interface ConnectionFactory { Connection open() throws SQLException; }

    /** Всяка операция затваря Connection, PreparedStatement и ResultSet чрез try-with-resources. */
    static final class JdbcBookStore implements BookStore {
        private final ConnectionFactory connections;
        JdbcBookStore(ConnectionFactory connections) { this.connections = connections; }
        @Override public List<Book> selectAll() throws SQLException {
            List<Book> books = new ArrayList<>();
            try (Connection connection = connections.open();
                 PreparedStatement statement = connection.prepareStatement(SELECT_SQL)) {
                statement.setQueryTimeout(15);
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        Number price = (Number) result.getObject("price");
                        Number qty = (Number) result.getObject("qty");
                        books.add(new Book(result.getInt("id"), result.getString("title"), result.getString("author"),
                                price == null ? null : price.doubleValue(), qty == null ? null : qty.intValue()));
                    }
                }
            }
            return books;
        }
        @Override public int insert(Book book) throws SQLException {
            try (Connection connection = connections.open();
                 PreparedStatement statement = connection.prepareStatement(INSERT_SQL)) {
                statement.setQueryTimeout(15);
                statement.setInt(1, book.id);
                if (book.title == null) { statement.setNull(2, Types.VARCHAR); } else { statement.setString(2, book.title); }
                if (book.author == null) { statement.setNull(3, Types.VARCHAR); } else { statement.setString(3, book.author); }
                if (book.price == null) { statement.setNull(4, Types.DOUBLE); } else { statement.setDouble(4, book.price); }
                if (book.qty == null) { statement.setNull(5, Types.INTEGER); } else { statement.setInt(5, book.qty); }
                return statement.executeUpdate();
            }
        }
        @Override public int delete(int id) throws SQLException {
            try (Connection connection = connections.open();
                 PreparedStatement statement = connection.prepareStatement(DELETE_SQL)) {
                statement.setQueryTimeout(15);
                statement.setInt(1, id);
                return statement.executeUpdate();
            }
        }
    }

    static final class BookTableModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] names = {"ID", "Title", "Author", "Price", "Qty"};
        private final Class<?>[] types = {Integer.class, String.class, String.class, Double.class, Integer.class};
        private ArrayList<Book> books = new ArrayList<>();
        void replace(List<Book> books) { this.books = new ArrayList<>(books); fireTableDataChanged(); }
        @Override public int getRowCount() { return books.size(); }
        @Override public int getColumnCount() { return names.length; }
        @Override public String getColumnName(int column) { return names[column]; }
        @Override public Class<?> getColumnClass(int column) { return types[column]; }
        @Override public boolean isCellEditable(int row, int column) { return false; }
        @Override public Object getValueAt(int row, int column) {
            Book book = books.get(row);
            switch (column) {
                case 0: return book.id;
                case 1: return book.title;
                case 2: return book.author;
                case 3: return book.price;
                case 4: return book.qty;
                default: throw new IndexOutOfBoundsException("column=" + column);
            }
        }
    }

    static final class BookForm extends JPanel {
        private static final long serialVersionUID = 1L;
        final JTextField[] fields = {new JTextField(22), new JTextField(22), new JTextField(22), new JTextField(22), new JTextField(22)};
        BookForm() {
            super(new GridBagLayout());
            String[] labels = {"ID *", "Title", "Author", "Price", "Qty"};
            GridBagConstraints c = new GridBagConstraints();
            c.insets = new Insets(5, 0, 5, 12);
            c.anchor = GridBagConstraints.WEST;
            for (int i = 0; i < fields.length; i++) {
                c.gridy = i; c.gridx = 0; c.weightx = 0; c.fill = GridBagConstraints.NONE;
                JLabel label = new JLabel(labels[i]);
                label.setLabelFor(fields[i]);
                add(label, c);
                c.gridx = 1; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
                add(fields[i], c);
            }
            c.gridx = 0; c.gridy = fields.length; c.gridwidth = 2;
            add(new JLabel("<html>* ID е задължително. Празните останали полета означават SQL NULL.<br>Title/Author: до 50 символа. Price: 12,50 или 12.50; Qty: цяло число.</html>"), c);
        }
        Book readBook() { return validateBook(fields[0].getText(), fields[1].getText(), fields[2].getText(), fields[3].getText(), fields[4].getText()); }
        void setFieldsEnabled(boolean value) { for (JTextField field : fields) { field.setEnabled(value); } }
    }

    interface Messages {
        void error(Component parent, String message);
        boolean confirm(Component parent, String message);
    }

    static final class SwingMessages implements Messages {
        @Override public void error(Component parent, String message) {
            JOptionPane.showMessageDialog(parent, message, "Книжарница", JOptionPane.ERROR_MESSAGE);
        }
        @Override public boolean confirm(Component parent, String message) {
            return JOptionPane.showConfirmDialog(parent, message, "Потвърждение за изтриване",
                    JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
        }
    }

    /** Само настройки от средата; паролата никога не е част от URL или изхода. */
    static final class DbConfig {
        final String url;
        private final String user;
        private final String password;
        private DbConfig(String url, String user, String password) { this.url = url; this.user = user; this.password = password; }
        static DbConfig fromEnvironment(Map<String, String> env) {
            String host = required(env, "BOOKSHOP_DB_HOST").trim();
            if (!host.matches("[A-Za-z0-9._-]+")) {
                throw new IllegalArgumentException("BOOKSHOP_DB_HOST трябва да е DNS име или IPv4 адрес без JDBC параметри. Портът се задава отделно.");
            }
            int port = parseInteger(env.getOrDefault("BOOKSHOP_DB_PORT", "1433"), "BOOKSHOP_DB_PORT", 1);
            if (port > 65535) { throw new IllegalArgumentException("BOOKSHOP_DB_PORT трябва да е между 1 и 65535."); }
            String trust = env.getOrDefault("BOOKSHOP_DB_TRUST_CERT", "false").trim();
            if (!trust.equalsIgnoreCase("true") && !trust.equalsIgnoreCase("false")) {
                throw new IllegalArgumentException("BOOKSHOP_DB_TRUST_CERT допуска само true или false.");
            }
            String url = "jdbc:sqlserver://" + host + ":" + port
                    + ";databaseName=ebookshop;encrypt=true;trustServerCertificate=" + trust.toLowerCase(java.util.Locale.ROOT)
                    + ";loginTimeout=10;socketTimeout=15000;applicationName=UI6Coursework;";
            return new DbConfig(url, required(env, "BOOKSHOP_DB_USER").trim(), required(env, "BOOKSHOP_DB_PASSWORD"));
        }
        private static String required(Map<String, String> env, String name) {
            String value = env.get(name);
            if (value == null || value.trim().isEmpty()) { throw new IllegalArgumentException("Липсва настройката " + name + ". Вижте README.md."); }
            return value;
        }
        Properties properties() {
            Properties result = new Properties();
            result.setProperty("user", user);
            result.setProperty("password", password);
            result.setProperty("sendStringParametersAsUnicode", "true");
            return result;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                Class.forName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
                DbConfig config = DbConfig.fromEnvironment(System.getenv());
                SampleCoursework app = new SampleCoursework(
                        new JdbcBookStore(() -> DriverManager.getConnection(config.url, config.properties())), new SwingMessages());
                app.frame = new JFrame("CourseWork Demo - UI 6");
                app.frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
                app.frame.addWindowListener(new WindowAdapter() {
                    @Override public void windowClosing(WindowEvent event) { app.requestExit(); }
                });
                app.frame.setJMenuBar(app.menuBar);
                app.frame.setContentPane(app.contentPane);
                app.frame.pack();
                app.frame.setMinimumSize(new Dimension(680, 380));
                app.frame.setLocationByPlatform(true);
                app.frame.setVisible(true);
                app.refreshTable();
            } catch (ClassNotFoundException ex) {
                JOptionPane.showMessageDialog(null, "Липсва Microsoft JDBC драйверът в lib. Вижте README.md.", "UI 6", JOptionPane.ERROR_MESSAGE);
            } catch (IllegalArgumentException ex) {
                JOptionPane.showMessageDialog(null, ex.getMessage(), "Настройки на UI 6", JOptionPane.ERROR_MESSAGE);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(null, "Приложението не можа да стартира. Проверете Java и README.md.", "UI 6", JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
