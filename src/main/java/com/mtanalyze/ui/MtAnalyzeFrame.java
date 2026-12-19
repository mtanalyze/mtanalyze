/*
 * Copyright 2026 Ralf Michael Schwarz
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.mtanalyze.ui;

import static com.mtanalyze.util.I18n.tr;


import com.mtanalyze.model.LineItem;
import com.mtanalyze.model.LineItemListener;
import com.mtanalyze.model.SwiftMessage;
import com.mtanalyze.config.SystemConfig;
import com.mtanalyze.parser.TagTable;
import com.mtanalyze.parser.HintDictionary;
import com.mtanalyze.parser.ReferenceMasker;
import com.mtanalyze.parser.AmountMasker;
import com.mtanalyze.parser.DateMasker;
import com.mtanalyze.ui.view.NotificationPanel;
import com.mtanalyze.ui.view.TagView;
import com.mtanalyze.util.FileChoosers;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.prefs.Preferences;
import java.util.stream.IntStream;
import java.util.stream.Collectors;

/**
 * Main application window. Hosts a tab strip of independent {@link LineItemTab} workspaces —
 * each with its own MT Entries table, detail panel and file importer — plus the window-level
 * chrome shared by all of them (menu bar, status bar, settings).
 */
public class MtAnalyzeFrame extends JFrame {

    private static final String APP_NAME                 = "MT Analyze";
    private static final String GITHUB_URL               = "https://github.com/mtanalyze/mtanalyze";
    private static final String DEVELOPER_URL            = "https://www.linkedin.com/in/ralfschwarz/";
    private static final String MENU_PASTE              = tr("common.paste");
    private static final int    MAX_FORMAT_ERROR_LINES   = 20;
    private static final String SAVE_TITLE               = "save.title";
    private static final String UNTITLED                = tr("common.untitled");

    // -----------------------------------------------------------------------
    // Shared services (one instance for the whole window, used by every tab)
    // -----------------------------------------------------------------------
    private final transient SystemConfig        config    = new SystemConfig();
    private final transient HintDictionary      dict          = new HintDictionary();
    private final transient LineItemPanel.PrefKeys prefKeys;

    // -----------------------------------------------------------------------
    // Tabs
    // -----------------------------------------------------------------------
    private JTabbedPane           tabs;
    private JPanel                 contentHost;
    private CardLayout             contentCards;
    private final List<LineItemTab>  openTabs = new ArrayList<>();
    private int                   untitledCounter = 0;
    private int                   tabIdSeq        = 0;
    /** Direction chosen for the last pasted Block 4, preselected for the next one. */
    private RjeImporter.Direction lastPasteDirection = RjeImporter.Direction.INPUT;

    // UI fields – shared window chrome
    // -----------------------------------------------------------------------
    private JLabel             statusLabel;

    private static final Preferences PREFS = Preferences.userNodeForPackage(MtAnalyzeFrame.class);
    private static final String PREF_COL_ORDER  = "col_order";
    private static final String PREF_COL_VIS    = "col_visibility";
    private static final String PREF_LAST_FILE         = "last_file";
    private static final String PREF_WIN_X      = "win_x";
    private static final String PREF_WIN_Y      = "win_y";
    private static final String PREF_WIN_W      = "win_w";
    private static final String PREF_WIN_H      = "win_h";

    static final String PREF_THEME                = "theme";
    static final String THEME_LIGHT             = "Light";
    static final String THEME_DARK              = "Dark";

    private JButton    menuSearchBtn;

    private JRadioButtonMenuItem menuNotifications;
    private JRadioButtonMenuItem menuTags;
    private JRadioButtonMenuItem menuSource;
    private JRadioButtonMenuItem menuComponents;
    private JRadioButtonMenuItem menuCompare;

    private static final String ERROR_TITLE         = tr("common.error");

    // -----------------------------------------------------------------------
    // Constructor / UI setup
    // -----------------------------------------------------------------------
    public MtAnalyzeFrame() {
        super(APP_NAME + " " + loadVersion());
        prefKeys = new LineItemPanel.PrefKeys(PREF_COL_ORDER, PREF_COL_VIS);
        initUI();
    }

    private void initUI() {
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setSize(1280, 820);
        setLocationRelativeTo(null);
        setupIcons();
        setupMenuBar();
        setupStatusBar();
        assembleMainLayout();
        openNewTab();
        bindGlobalShortcuts();
    }

    private void setupIcons() {
        setIconImages(IntStream.of(16, 24, 32, 48, 64, 128).mapToObj(AppIcon::createAppIcon).collect(Collectors.toList()));
    }

    private void setupMenuBar() {
        FrameMenuBar.Items items = FrameMenuBar.build(createMenuCallbacks());
        setJMenuBar(items.menuBar());
        menuSearchBtn        = items.searchButton();
        menuNotifications    = items.menuNotifications();
        menuTags             = items.menuTags();
        menuSource           = items.menuSource();
        menuComponents       = items.menuComponents();
        menuCompare          = items.menuCompare();
    }

    private FrameMenuBar.Callbacks createMenuCallbacks() {
        FrameMenuBar.FileActions file = new FrameMenuBar.FileActions(
            this::openNewTab,
            this::onOpenFile,
            () -> withActiveTab(LineItemTab::save),
            () -> closeTab(tabs.getSelectedIndex())
        );
        FrameMenuBar.AppActions app = new FrameMenuBar.AppActions(
            file,
            this::showSettings,
            this::showSearchPopup,
            () -> HelpDialog.show(this),
            this::showAboutDialog
        );
        FrameMenuBar.ViewActions view = new FrameMenuBar.ViewActions(
            () -> withActiveTab(t -> t.switchDetailCard(DetailPanelController.NOTIFICATIONS)),
            () -> withActiveTab(t -> t.switchDetailCard(DetailPanelController.INSPECTOR)),
            () -> withActiveTab(t -> t.switchDetailCard(DetailPanelController.EDITOR)),
            () -> withActiveTab(LineItemTab::switchToComponents),
            () -> withActiveTab(t -> t.switchDetailCard(DetailPanelController.COMPARE))
        );
        return new FrameMenuBar.Callbacks(app, this::populateEditMenu, view);
    }

    private void showSettings() {
        SettingsDialog.show(this, PREFS, new SettingsDialog.Config(
            new SettingsDialog.Config.ThemeConfig(this::applyTheme),
            new SettingsDialog.Config.SystemKeys(
                config::getDefaultSenderBic, config::getDefaultReceiverBic,
                config::getBicList,
                config::getCopyFormat,
                config::getLanguage,
                config::saveSettings)));
    }

    private void populateEditMenu(JMenu menu) {
        java.awt.Component fo = KeyboardFocusManager.getCurrentKeyboardFocusManager().getPermanentFocusOwner();
        if (fo instanceof JTextField) {
            JTextField tf = (JTextField) fo;
            boolean hasSel = tf.getSelectedText() != null && !tf.getSelectedText().isEmpty();
            int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMask();
            JMenuItem copyItem  = new JMenuItem(tr("common.copy"),  ToolbarIcons.menuCopy());
            JMenuItem cutItem   = new JMenuItem(tr("common.cut"));
            JMenuItem pasteItem = new JMenuItem(MENU_PASTE, ToolbarIcons.menuPaste());
            copyItem .setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_C, menuMask));
            cutItem  .setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_X, menuMask));
            pasteItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_V, menuMask));
            FrameLayout.wireTextMenuItems(tf, hasSel, copyItem, cutItem, pasteItem, menu::add);
            return;
        }
        LineItemTab t = activeTab();
        if (t == null) return;
        JTable tbl = t.focusedTable != null ? t.focusedTable : t.lineItemPanel.getTable();
        int viewRow = tbl.getSelectedRow();
        int viewCol = tbl.getSelectedColumn();

        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMask();
        if (tbl == t.tagPanel.getTable()) {
            copyPopupItemsToMenu(t.tagPanel.buildContextMenu(viewRow, viewCol), menu);
            menu.addSeparator();
            JMenuItem pasteItem = new JMenuItem(MENU_PASTE, ToolbarIcons.menuPaste());
            pasteItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_V, menuMask));
            pasteItem.addActionListener(e -> t.showAppendTextDialog());
            menu.add(pasteItem);
        } else if (tbl.getRowCount() == 0) {
            JMenuItem pasteItem = new JMenuItem(MENU_PASTE, ToolbarIcons.menuPaste());
            pasteItem.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_V, menuMask));
            pasteItem.addActionListener(e -> t.showAppendTextDialog());
            menu.add(pasteItem);
            JMenuItem appendItem = new JMenuItem(tr("common.append"), ToolbarIcons.menuAppendFile());
            appendItem.addActionListener(e -> onAppendFile());
            menu.add(appendItem);
        } else {
            int modelRow = viewRow >= 0 ? t.lineItemPanel.getTable().convertRowIndexToModel(viewRow) : -1;
            int safeViewRow = (viewRow >= 0 && viewRow < tbl.getRowCount()) ? viewRow : -1;
            int safeViewCol = Math.max(viewCol, 0);
            copyPopupItemsToMenu(t.lineItemPanel.buildRowContextMenu(modelRow, safeViewRow, safeViewCol), menu);
        }
    }

    private static void copyPopupItemsToMenu(JPopupMenu popup, JMenu menu) {
        for (java.awt.Component c : popup.getComponents()) {
            if (c instanceof JSeparator) {
                menu.addSeparator();
            } else if (c instanceof JMenuItem) {
                JMenuItem src = (JMenuItem) c;
                JMenuItem copy = src instanceof JCheckBoxMenuItem
                        ? new JCheckBoxMenuItem(src.getText(), src.getIcon(), src.isSelected())
                        : new JMenuItem(src.getText(), src.getIcon());
                copy.setEnabled(src.isEnabled());
                copy.setAccelerator(src.getAccelerator());
                Arrays.stream(src.getActionListeners()).forEach(copy::addActionListener);
                menu.add(copy);
            }
        }
    }

    /** Ctrl+F focuses the active tab's MT Entries search field (search only applies to that
     *  view, not the Detail panel); Ctrl+D toggles the active tab's detail panel; Ctrl+N opens
     *  a new tab. */
    private void bindGlobalShortcuts() {
        InputMap  im = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = getRootPane().getActionMap();

        im.put(KeyStroke.getKeyStroke("ctrl F"), "focusSearch");
        am.put("focusSearch", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { showSearchPopup(); }
        });

        im.put(KeyStroke.getKeyStroke("ctrl D"), "toggleDetail");
        am.put("toggleDetail", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { withActiveTab(t -> t.detailCtrl.toggle()); }
        });
    }

    private void showSearchPopup() {
        LineItemTab t = activeTab();
        if (t == null) return;
        SearchPopup.show(menuSearchBtn, t.lineItemPanel.getSearchField(),
            t.lineItemPanel.finClearBtn, t.lineItemPanel.finPrevBtn,
            t.lineItemPanel.finNextBtn, t.lineItemPanel.finMatchLabel);
    }

    private void setupStatusBar() {
        statusLabel = new JLabel(tr("status.ready"));
        statusLabel.setBorder(new EmptyBorder(2, 8, 2, 8));
    }

    // -----------------------------------------------------------------------
    // Tab management
    // -----------------------------------------------------------------------

    private LineItemTab activeTab() {
        if (tabs == null) return null;
        int idx = tabs.getSelectedIndex();
        return (idx >= 0 && idx < openTabs.size()) ? openTabs.get(idx) : null;
    }

    /** Runs {@code action} against the active tab, if any. */
    private void withActiveTab(java.util.function.Consumer<LineItemTab> action) {
        LineItemTab t = activeTab();
        if (t != null) action.accept(t);
    }

    private LineItemTab openNewTab() {
        LineItemTab tab = new LineItemTab();
        openTabs.add(tab);
        // The JTabbedPane only ever shows the tab strip (see assembleMainLayout) — each tab's
        // real content lives in contentHost's CardLayout instead, switched in onActiveTabChanged().
        JPanel dummyPage = new JPanel();
        dummyPage.setPreferredSize(new Dimension(0, 0));
        tabs.addTab(tab.title, dummyPage);
        contentHost.add(tab.content, tab.cardId);
        tabs.setSelectedIndex(openTabs.size() - 1);
        onActiveTabChanged();
        return tab;
    }

    private void closeTab(int idx) {
        if (idx < 0 || idx >= openTabs.size()) return;
        LineItemTab closed = openTabs.remove(idx);
        tabs.removeTabAt(idx);
        contentHost.remove(closed.content);
        if (openTabs.isEmpty()) openNewTab();
    }

    private void onActiveTabChanged() {
        LineItemTab t = activeTab();
        if (t == null) return;
        contentCards.show(contentHost, t.cardId);
        statusLabel.setText(t.statusText);
        t.detailCtrl.syncButtons();
    }

    // -----------------------------------------------------------------------

    private void assembleMainLayout() {
        tabs = new JTabbedPane();
        tabs.putClientProperty("JTabbedPane.tabClosable", true);
        tabs.putClientProperty("JTabbedPane.tabCloseToolTipText", tr("tab.close.tooltip"));
        tabs.putClientProperty("JTabbedPane.tabCloseCallback", (IntConsumer) this::closeTab);
        JButton newTabBtn = new JButton("+");
        newTabBtn.setMargin(new Insets(1, 6, 1, 6));
        newTabBtn.setToolTipText(tr("tab.new.tooltip"));
        newTabBtn.addActionListener(e -> openNewTab());
        tabs.putClientProperty("JTabbedPane.trailingComponent", newTabBtn);
        tabs.addChangeListener(e -> onActiveTabChanged());

        contentCards = new CardLayout();
        contentHost  = new JPanel(contentCards);

        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBorder(BorderFactory.createEtchedBorder());
        statusBar.add(statusLabel, BorderLayout.WEST);

        // Tab strip at the bottom, Excel-sheet-style; the tab pane itself never shows
        // real content (see openNewTab), so it collapses to just the strip's height.
        JPanel bottomArea = new JPanel(new BorderLayout());
        bottomArea.add(tabs,      BorderLayout.NORTH);
        bottomArea.add(statusBar, BorderLayout.SOUTH);

        JPanel root = new JPanel(new BorderLayout(4, 4));
        root.setBorder(new EmptyBorder(4, 4, 4, 4));
        root.add(contentHost, BorderLayout.CENTER);
        root.add(bottomArea,  BorderLayout.SOUTH);
        setContentPane(root);

        int wx = PREFS.getInt(PREF_WIN_X, Integer.MIN_VALUE);
        if (wx != Integer.MIN_VALUE) {
            Rectangle saved = new Rectangle(wx, PREFS.getInt(PREF_WIN_Y, 0),
                    PREFS.getInt(PREF_WIN_W, 1280), PREFS.getInt(PREF_WIN_H, 820));
            // Ignore a saved position left over from a monitor that is no longer connected
            // (or a resolution change) — otherwise the window would restore off-screen and
            // appear not to open at all. The default centered bounds set above stay in effect.
            if (isOnScreen(saved)) setBounds(saved);
        }

        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) { saveWindowPrefs(); }
            @Override public void componentMoved  (java.awt.event.ComponentEvent e) { saveWindowPrefs(); }
        });
    }

    private void saveWindowPrefs() {
        PREFS.putInt(PREF_WIN_X, getX()); PREFS.putInt(PREF_WIN_Y, getY());
        PREFS.putInt(PREF_WIN_W, getWidth()); PREFS.putInt(PREF_WIN_H, getHeight());
    }

    /** True when {@code bounds} overlaps at least one currently connected screen. */
    private static boolean isOnScreen(Rectangle bounds) {
        return Arrays.stream(GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
                .anyMatch(gd -> gd.getDefaultConfiguration().getBounds().intersects(bounds));
    }

    // -----------------------------------------------------------------------
    // Load file
    // -----------------------------------------------------------------------
    private JFileChooser createSwiftFileChooser(String title) {
        JFileChooser fc = FileChoosers.create();
        fc.setDialogTitle(title);
        fc.setFileFilter(new FileNameExtensionFilter(
            tr("file.filter"),
            "rje", "txt"));
        fc.setAcceptAllFileFilterUsed(true);
        return restoreLastDir(fc);
    }

    private JFileChooser restoreLastDir(JFileChooser fc) {
        String lastFile = PREFS.get(PREF_LAST_FILE, "");
        if (!lastFile.isEmpty()) {
            File lastDir = new File(lastFile).getParentFile();
            if (lastDir != null && lastDir.exists()) fc.setCurrentDirectory(lastDir);
        }
        return fc;
    }

    // -----------------------------------------------------------------------

    private void onOpenFile() {
        JFileChooser fc = createSwiftFileChooser(tr("file.open.title"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File file = fc.getSelectedFile();
        openNewTab().loadFile(file);
    }

    private void onAppendFile() {
        LineItemTab t = activeTab();
        if (t == null) return;
        JFileChooser fc = createSwiftFileChooser(tr("file.append.title"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
            t.appendFile(fc.getSelectedFile());
    }

    // -----------------------------------------------------------------------
    // About dialog / utilities
    // -----------------------------------------------------------------------
    /** "1 message", "5 messages" in the language of the user interface. */
    private static String messageCount(int n) {
        return tr("common.messages", n);
    }

    static String loadVersion() {
        try (InputStream in = MtAnalyzeFrame.class.getResourceAsStream("/version.properties")) {
            if (in != null) {
                Properties p = new Properties();
                p.load(in);
                return p.getProperty("version", "unknown");
            }
        } catch (IOException e) {
            // fall through
        }
        return "unknown";
    }

    private void showAboutDialog() {
        JDialog dlg = new JDialog(this, tr("about.title"), true);
        dlg.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dlg.setContentPane(buildAboutPanel());
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private static JPanel buildAboutPanel() {
        JPanel panel = createBackdropPanel();

        JLabel title   = aboutLabel(APP_NAME,                            22f, Font.BOLD,   BrandTheme.FG);
        JLabel version = aboutLabel(tr("about.version", loadVersion()),          12f, Font.PLAIN,  BrandTheme.SUB);
        JLabel copy    = aboutLabel("© 2026 Ralf Michael Schwarz",           12f, Font.PLAIN,  BrandTheme.FG);
        JLabel devLink = linkLabel("<html><a href=''>linkedin.com/in/ralfschwarz</a></html>", DEVELOPER_URL);
        JLabel license = aboutLabel(tr("about.license"),
                                                                         11f, Font.PLAIN,  BrandTheme.SUB);
        JLabel depsHdr = aboutLabel(tr("about.deps"),      11f, Font.PLAIN,  BrandTheme.SUB);
        JLabel dep1    = aboutLabel(tr("about.dep.prowide"),
                                                                         11f, Font.PLAIN,  BrandTheme.FG);
        JLabel dep2    = aboutLabel(tr("about.dep.flatlaf"),
                                                                         11f, Font.PLAIN,  BrandTheme.FG);
        JLabel swift   = aboutLabel(tr("about.trademark"),
                                                                         10f, Font.ITALIC, BrandTheme.SUB);

        JLabel github = linkLabel("<html><a href=''>github.com/mtanalyze/mtanalyze</a></html>", GITHUB_URL);

        addRow(panel, title,    6);
        addRow(panel, version,  4);
        addRow(panel, github,  14);
        addAboutDivider(panel);
        addRow(panel, copy,     4);
        addRow(panel, devLink,  4);
        addRow(panel, license, 14);
        addAboutDivider(panel);
        addRow(panel, depsHdr,  4);
        addRow(panel, dep1,     2);
        addRow(panel, dep2,    14);
        addAboutDivider(panel);
        panel.add(swift);
        return panel;
    }

    /** A vertical box panel with the brand background, the constellation backdrop and a bordered frame. */
    private static JPanel createBackdropPanel() {
        JPanel panel = new JPanel() {
            @Override protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                Graphics2D g = (Graphics2D) g0.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                                       RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    BrandTheme.paintBackdrop(g, getWidth(), getHeight());
                } finally {
                    g.dispose();
                }
            }
        };
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(BrandTheme.BG);
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BrandTheme.BORDER, 1),
            new EmptyBorder(20, 36, 18, 36)));
        return panel;
    }

    @SuppressWarnings("MagicConstant") // callers pass Font.PLAIN/BOLD/ITALIC constants
    private static JLabel aboutLabel(String text, float size, int style, Color fg) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(style, size));
        l.setForeground(fg);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    /** A centred, clickable label that opens {@code url} in the system browser. */
    private static JLabel linkLabel(String html, String url) {
        JLabel l = aboutLabel(html, 11f, Font.PLAIN, BrandTheme.SUB);
        l.setHorizontalAlignment(SwingConstants.CENTER);
        l.setMaximumSize(new Dimension(Integer.MAX_VALUE, l.getPreferredSize().height));
        l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        l.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                try { Desktop.getDesktop().browse(new java.net.URI(url)); }
                catch (Exception ex) { JOptionPane.showMessageDialog(null, ex.getMessage()); }
            }
        });
        return l;
    }

    private static void addRow(JPanel p, Component c, int vgap) {
        p.add(c);
        p.add(Box.createVerticalStrut(vgap));
    }

    private static void addAboutDivider(JPanel p) {
        JComponent div = new JComponent() {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 1); }
            @Override public Dimension getPreferredSize() { return new Dimension(1, 1); }
            @Override protected void paintComponent(Graphics g) {
                g.setColor(BrandTheme.BORDER);
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        div.setAlignmentX(Component.CENTER_ALIGNMENT);
        p.add(div);
        p.add(Box.createVerticalStrut(8));
    }

    // -----------------------------------------------------------------------
    private void applyTheme(String theme) {
        try {
            setupThemeLookAndFeel(theme);
            installAlternateRowColor(theme);
            com.formdev.flatlaf.FlatLaf.updateUI();
        } catch (UnsupportedLookAndFeelException ex) { /* L&F not available */ }
    }

    private static void setupThemeLookAndFeel(String theme) throws UnsupportedLookAndFeelException {
        UIManager.setLookAndFeel(isDarkTheme(theme)
            ? new com.formdev.flatlaf.FlatDarkLaf()
            : new com.formdev.flatlaf.FlatLightLaf());
    }

    static void installAlternateRowColor(String theme) {
        // Subtle stripe visible in both themes; FlatLaf's prepareRenderer() applies
        // this automatically to DefaultTableCellRenderer-based columns.
        UIManager.put("Table.alternateRowColor",
            isDarkTheme(theme) ? new Color(52, 56, 65) : new Color(237, 242, 252));
    }

    static boolean isDarkTheme(String theme) {
        return !THEME_LIGHT.equals(theme);
    }

    public static void launch() {
        System.setProperty("apple.awt.application.name", APP_NAME);
        System.setProperty("com.apple.mrj.application.apple.menu.about.name", APP_NAME);
        setDockIcon();
        // Swing's own texts (OK / Cancel buttons, file chooser) in the language of the user interface
        JComponent.setDefaultLocale(com.mtanalyze.util.I18n.locale());
        Preferences prefs = Preferences.userNodeForPackage(MtAnalyzeFrame.class);
        final String theme = prefs.get(PREF_THEME, THEME_DARK);
        SwingUtilities.invokeLater(() -> {
            try {
                setupThemeLookAndFeel(theme);
            } catch (UnsupportedLookAndFeelException ex) {
                com.formdev.flatlaf.FlatDarkLaf.setup();
            }
            installAlternateRowColor(theme);
            MtAnalyzeFrame frame = new MtAnalyzeFrame();
            frame.setVisible(true);
        });
    }

    private static void setDockIcon() {
        try {
            // java.awt.Taskbar exists from Java 9 on, so it is looked up reflectively
            Class<?> taskbarClass = Class.forName("java.awt.Taskbar");
            Class<?> featureClass = Class.forName("java.awt.Taskbar$Feature");
            Object taskbar = taskbarClass.getMethod("getTaskbar").invoke(null);
            Object iconFeature = featureClass.getField("ICON_IMAGE").get(null);
            if (Boolean.TRUE.equals(taskbarClass.getMethod("isSupported", featureClass).invoke(taskbar, iconFeature)))
                taskbarClass.getMethod("setIconImage", java.awt.Image.class).invoke(taskbar, AppIcon.createAppIcon(128));
        } catch (ReflectiveOperationException | SecurityException ignored) {
            // Java 8, or not supported on this platform
        }
    }

    // =========================================================================================
    // LineItemTab – one self-contained workspace (entries table + detail panel + importer).
    // Inner (non-static) so it can reach the window's shared services and dialog helpers
    // the same way the old single-workspace code did.
    // =========================================================================================
    private final class LineItemTab {

        final LineItemPanel          lineItemPanel;
        final TagView                tagPanel;
        final DetailPanelController  detailCtrl;
        final JComponent             content;
        final String                 cardId;
        final List<LineItemListener> selectionListeners = new ArrayList<>();

        JTable focusedTable;
        String statusText = tr("status.ready");
        String title;

        LineItemTab() {
            title  = UNTITLED + " " + (++untitledCounter);
            cardId = "tab" + (++tabIdSeq);

            lineItemPanel = new LineItemPanel(createLineItemPanelHost(), PREFS, prefKeys, dict);
            lineItemPanel.init();

            tagPanel = new TagView(createTagPanelHost(), PREFS, dict);
            selectionListeners.add(tagPanel);
            tagPanel.setOnComponentsToggled(active -> {
                if (Boolean.TRUE.equals(active)) switchToComponents();
                else                             deactivateComponents(true);
            });
            trackFocus(tagPanel.getTable());
            trackFocus(lineItemPanel.getTable());

            JPanel lineItemsPanel = lineItemPanel.buildContentPanel();

            detailCtrl = new DetailPanelController(tagPanel, this::syncDetailMenuItems,
                    dict, config::getCopyFormat);
            JPanel detailCardPanel = detailCtrl.buildCardPanel();
            detailCtrl.sourcePanel().setErrorLines(message -> FormatCheck.check(message, "").stream()
                    .map(FormatCheck.Finding::line)
                    .collect(Collectors.toSet()));
            selectionListeners.add(detailCtrl.sourcePanel());
            selectionListeners.add(detailCtrl.diffPanel());

            JSplitPane innerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, lineItemsPanel, detailCardPanel);
            innerSplit.setResizeWeight(0.65);
            detailCtrl.setSplit(innerSplit);
            JPanel detailBar = detailCtrl.buildDetailBar();

            JPanel center = new JPanel(new BorderLayout(0, 0));
            center.add(innerSplit, BorderLayout.CENTER);
            center.add(detailBar,  BorderLayout.EAST);
            content = center;

            SwingUtilities.invokeLater(detailCtrl::collapse);
        }

        // -------------------------------------------------------------------
        // Host implementations
        // -------------------------------------------------------------------

        private LineItemPanel.Host createLineItemPanelHost() {
            return new LineItemPanel.Host() {
                @Override public void onRowSelected(int modelRow) {
                    detailCtrl.expandIfNeeded();
                    dispatchSingleLineItem(modelRow);
                }
                @Override public void onMultipleRowsSelected(List<LineItem> entries) {
                    detailCtrl.expandIfNeeded();
                    for (LineItemListener l : selectionListeners) l.onMultipleLineItems(entries);
                }
                @Override public void onRowDeselected() {
                    collapseDetailPanel();
                    dispatchDeselect();
                }
                @Override public void onFilesDropped(List<File> files) { appendDroppedFiles(files); }
                @Override public void focusDetailTag(LineItem item, ColumnDef cd) {
                    int tagIndex = tagPanel.findTagIndex(item, cd);
                    if (tagIndex < 0) return;
                    switchDetailCard(DetailPanelController.EDITOR);
                    detailCtrl.expandIfNeeded();
                    detailCtrl.sourcePanel().selectTag(item, tagIndex);
                }
                @Override public void switchDetailCard(String card) { LineItemTab.this.switchDetailCard(card); }
                @Override public void showAppendTextDialog() { LineItemTab.this.showAppendTextDialog(); }
                @Override public void appendFile() { MtAnalyzeFrame.this.onAppendFile(); }
                @Override public void maskAmounts() { LineItemTab.this.maskAmounts(); }
                @Override public void copyTable(JTable table) { copyTableToClipboard(table); }
                @Override public void setStatus(String message) { setStatusText(message); }
            };
        }

        private TagView.Host createTagPanelHost() {
            return new TagView.Host() {
                @Override public JMenuItem makeCopyCellItem(JTable t, int vr, int vc) { return LineItemTab.this.makeCopyCellItem(t, vr, vc); }
                @Override public JMenuItem makeCopyTableItem(JTable t) { return LineItemTab.this.makeCopyTableItem(t); }
            };
        }

        // -------------------------------------------------------------------
        // Per-tab behaviour (mirrors what used to be single frame-level methods)
        // -------------------------------------------------------------------

        /** Registers a focus-tracking listener so the Edit menu knows which table is active. */
        private void trackFocus(JTable table) {
            table.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) {
                    focusedTable = table;
                }
            });
            table.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) {
                    focusedTable = table;
                }
            });
        }

        private JMenuItem makeCopyCellItem(JTable table, int viewRow, int viewCol) {
            JMenuItem item = new JMenuItem(tr("common.copy"), ToolbarIcons.menuCopy());
            item.addActionListener(ae -> copyCellToClipboard(table, viewRow, viewCol));
            return item;
        }

        private void copyCellToClipboard(JTable table, int viewRow, int viewCol) {
            Object value = table.getValueAt(viewRow, viewCol);
            String text  = value != null ? value.toString() : "";
            Toolkit.getDefaultToolkit()
                   .getSystemClipboard()
                   .setContents(new StringSelection(text), null);
            if (statusLabel != null) statusLabel.setText(tr("status.cellCopied"));
        }

        private JMenuItem makeCopyTableItem(JTable table) {
            JMenuItem item = new JMenuItem(tr("common.copyTable"), ToolbarIcons.menuCopyTable());
            item.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_T,
                Toolkit.getDefaultToolkit().getMenuShortcutKeyMask()));
            item.addActionListener(ae -> copyTableToClipboard(table));
            return item;
        }

        private void copyTableToClipboard(JTable table) {
            String tsv = FilterSupport.buildTableText(table, config.getCopyFormat());
            Toolkit.getDefaultToolkit()
                   .getSystemClipboard()
                   .setContents(new StringSelection(tsv), null);
            if (statusLabel != null) statusLabel.setText(tr("status.tableCopied"));
        }

        private void warnLimitReached() {
            int max = config.getMaxEntries();
            JOptionPane.showMessageDialog(MtAnalyzeFrame.this,
                    tr("limit.message", max),
                    tr("limit.title"), JOptionPane.WARNING_MESSAGE);
        }

        void onFileLoaded(ImportBatch batch, File file) {
            notifyProwideLog(batch);
            if (batch.totalParsed == 0) { error(tr("load.noMessages")); return; }
            tagPanel.clear();
            lineItemPanel.clearSearch();
            lineItemPanel.loadBatch(batch.messages, batch.columnDefs);
            lineItemPanel.applyColumnPrefs();
            lineItemPanel.rebuildPositionTable();
            selectFirstRow();
            int n = batch.totalParsed;
            setStatus(tr("load.status", file.getAbsolutePath()));
            detailCtrl.notificationPanel().addNotification(NotificationPanel.Type.INFO, tr("load.notification"),
                tr("load.detail", file.getName(), messageCount(n)));
            PREFS.put(PREF_LAST_FILE, file.getAbsolutePath());
            updateTitle(file.getName());
            notifyBatchErrors(batch.errors);
            if (batch.limitReached) warnLimitReached();
        }

        void onContentAppended(ImportBatch batch) {
            lineItemPanel.mergeBatch(batch.messages, batch.columnDefs);
            lineItemPanel.applyColumnPrefs();
            lineItemPanel.rebuildPositionTable();
            setStatus(tr("append.status", messageCount(batch.totalParsed)));
            notifyBatchErrors(batch.errors);
            notifyProwideLog(batch);
            if (batch.limitReached) warnLimitReached();
        }

        void onFileAppended(File file) {
            int total = lineItemPanel.getLoadedMessages().size();
            setStatus(tr("append.status", file.getAbsolutePath()));
            detailCtrl.notificationPanel().addNotification(NotificationPanel.Type.INFO, tr("append.notification"),
                tr("append.detail", file.getName(), total));
        }

        /** Reads an RJE file into this tab. */
        void loadFile(File file) {
            try {
                onFileLoaded(RjeImporter.fromFile(file, config.getMaxEntries()), file);
            } catch (IOException ex) {
                fileError("error.loading", ex);
            }
        }

        /** Writes all messages of this tab, filtered rows included, {@code $}-separated to an RJE file. */
        void save() {
            List<SwiftMessage> msgs = lineItemPanel.getLoadedMessages();
            if (msgs.isEmpty()) {
                JOptionPane.showMessageDialog(MtAnalyzeFrame.this, tr("save.empty"),
                        tr(SAVE_TITLE), JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            File file = chooseSaveFile();
            if (file == null) return;
            String rje = msgs.stream().map(m -> m.raw().message()).collect(Collectors.joining("$"));
            try {
                Files.write(file.toPath(), rje.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ex) {
                fileError("error.saving", ex);
                return;
            }
            PREFS.put(PREF_LAST_FILE, file.getAbsolutePath());
            updateTitle(file.getName());
            setStatus(tr("save.status", file.getAbsolutePath()));
            detailCtrl.notificationPanel().addNotification(NotificationPanel.Type.INFO, tr("save.notification"),
                tr("load.detail", file.getName(), messageCount(msgs.size())));
        }

        /** The file to save to, {@code .rje} added when no extension was typed; {@code null} when cancelled. */
        private File chooseSaveFile() {
            JFileChooser fc = createSwiftFileChooser(tr(SAVE_TITLE));
            if (fc.showSaveDialog(MtAnalyzeFrame.this) != JFileChooser.APPROVE_OPTION) return null;
            File file = fc.getSelectedFile();
            if (file.getName().indexOf('.') < 0) file = new File(file.getParentFile(), file.getName() + ".rje");
            if (file.exists() && JOptionPane.showConfirmDialog(MtAnalyzeFrame.this,
                    tr("save.overwrite", file.getName()), tr(SAVE_TITLE),
                    JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return null;
            return file;
        }

        /** Appends the messages of an RJE file to this tab; returns whether any message was added. */
        boolean appendFile(File file) {
            try {
                if (finalizeAppend(RjeImporter.fromFile(file, config.getMaxEntries())) > 0) {
                    onFileAppended(file);
                    return true;
                }
            } catch (IOException ex) {
                fileError("error.appending", ex);
            }
            return false;
        }

        /**
         * Appends pasted text: RJE content (complete messages) as is, a bare Block 4 or a field
         * table (Tag, Qualifier, Wert) wrapped into a message with the configured BICs after
         * asking for its type.
         * Returns the number parsed, -1 on errors only, 0 if empty or cancelled.
         */
        int appendFromContent(String pasted) {
            String text = pasted.trim();
            if (!text.contains("{1:") && !com.mtanalyze.convert.Setr027ToMt515.isSetr027(text)) {
                String table = TagTable.toBlock4(text);
                if (table != null) text = table;
                Block4Header header = promptBlock4Header();
                if (header == null) return 0;
                text = RjeImporter.wrapBlock4(text, header.mtType(), header.sender(), header.receiver(), header.direction());
            }
            return finalizeAppend(RjeImporter.fromText(text, config.getMaxEntries()));
        }

        private final class Block4Header {
            private final String mtType;
            private final String sender;
            private final String receiver;
            private final RjeImporter.Direction direction;

            private Block4Header(String mtType,
                    String sender,
                    String receiver,
                    RjeImporter.Direction direction) {
                this.mtType = mtType;
                this.sender = sender;
                this.receiver = receiver;
                this.direction = direction;
            }

            String mtType() { return mtType; }
            String sender() { return sender; }
            String receiver() { return receiver; }
            RjeImporter.Direction direction() { return direction; }
        }

        /** Asks for the message type, direction and BICs of a pasted Block 4; the BICs default to the Settings. */
        private Block4Header promptBlock4Header() {
            JComboBox<String> typeCombo = new JComboBox<>(LineItemPanelModel.supportedTypes().toArray(new String[0]));
            JComboBox<String> sender   = SettingsDialog.bicCombo(config.getBicList(), config.getDefaultSenderBic());
            JComboBox<String> receiver = SettingsDialog.bicCombo(config.getBicList(), config.getDefaultReceiverBic());
            JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
            JComboBox<RjeImporter.Direction> directionCombo = new JComboBox<>(RjeImporter.Direction.values());
            directionCombo.setSelectedItem(lastPasteDirection);
            // The default BICs are meant for an input message (own BIC sends): for an output message
            // the roles are reversed, so sender and receiver swap places whenever the direction changes.
            if (lastPasteDirection == RjeImporter.Direction.OUTPUT) swapBics(sender, receiver);
            directionCombo.addItemListener(e -> {
                if (e.getStateChange() == java.awt.event.ItemEvent.SELECTED) swapBics(sender, receiver);
            });
            form.add(new JLabel(tr("paste.type"))); form.add(typeCombo);
            form.add(new JLabel(tr("paste.direction")));    form.add(directionCombo);
            form.add(new JLabel(tr("paste.sender")));   form.add(sender);
            form.add(new JLabel(tr("paste.receiver"))); form.add(receiver);
            int result = JOptionPane.showConfirmDialog(MtAnalyzeFrame.this,
                    new Object[]{tr("paste.header"), form},
                    tr("paste.title"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (result != JOptionPane.OK_OPTION) return null;
            lastPasteDirection = (RjeImporter.Direction) directionCombo.getSelectedItem();
            String senderBic   = SettingsDialog.comboText(sender);
            String receiverBic = SettingsDialog.comboText(receiver);
            offerToAddBics(senderBic, receiverBic);
            return new Block4Header((String) typeCombo.getSelectedItem(), senderBic, receiverBic, lastPasteDirection);
        }

        /** Swaps what the two BIC combos show, typed or selected. */
        private void swapBics(JComboBox<String> sender, JComboBox<String> receiver) {
            String s = SettingsDialog.comboText(sender);
            sender.setSelectedItem(SettingsDialog.comboText(receiver));
            receiver.setSelectedItem(s);
        }

        /** Offers to add typed BICs that are not in the BIC list of the Settings to that list. */
        private void offerToAddBics(String... typed) {
            List<String> list = config.getBicList();
            List<String> added = SettingsDialog.newBics(list, typed);
            if (added.isEmpty() || !SettingsDialog.confirmAddBics(MtAnalyzeFrame.this, added)) return;
            List<String> all = new ArrayList<>(list);
            all.addAll(added);
            config.saveBicList(all);
        }

        private int finalizeAppend(ImportBatch batch) {
            if (batch.totalParsed > 0) {
                onContentAppended(batch);
                return batch.totalParsed;
            }
            if (batch.errors > 0 || !batch.prowideLog.isEmpty()) {
                onContentAppended(batch);
                return -1;  // signals AppendTextDialog to close and show notifications
            }
            return 0;  // truly empty input – keep dialog open for retry
        }

        /** Reports a failed file operation; {@code messageKey} is the text of the dialog, e.g. {@code error.loading}. */
        void fileError(String messageKey, Exception ex) {
            error(tr("error.status", ex.getMessage()));
            JOptionPane.showMessageDialog(MtAnalyzeFrame.this, tr(messageKey, ex.getMessage()),
                ERROR_TITLE, JOptionPane.ERROR_MESSAGE);
        }

        private void notifyBatchErrors(int errors) {
            if (errors <= 0) return;
            detailCtrl.notificationPanel().addNotification(NotificationPanel.Type.WARNING, tr("parse.errors.title"),
                tr("parse.errors.message", errors));
        }

        private void notifyFormatErrors(ImportBatch batch) {
            int total = batch.formatErrors.size();
            if (total == 0) return;
            List<FormatCheck.Finding> shown = new ArrayList<>(
                batch.formatErrors.subList(0, Math.min(total, MAX_FORMAT_ERROR_LINES)));
            List<String> links = shown.stream()
                .map(f -> "<u>" + escapeHtml(f.label()) + "</u>" + escapeHtml(f.text().substring(f.label().length())))
                .collect(Collectors.toList());
            String rest = total > shown.size() ? tr("format.errors.more", total - shown.size()) : "";
            detailCtrl.notificationPanel().addNotification(NotificationPanel.Type.WARNING,
                tr("format.errors.title", total), links, rest, i -> showFinding(shown.get(i)));
            switchDetailCard(DetailPanelController.NOTIFICATIONS);
            detailCtrl.expandIfNeeded();
        }

        private String escapeHtml(String text) {
            return text.replace("&", "&amp;").replace("<", "&lt;");
        }

        /** Selects the first row of the message, unless a filter hides it, and shows the line in its source. */
        private void showFinding(FormatCheck.Finding finding) {
            JTable table = lineItemPanel.getTable();
            for (int row = 0; row < table.getRowCount(); row++) {
                if (lineItemPanel.getMessageForRow(table.convertRowIndexToModel(row)) == finding.message()) {
                    table.setRowSelectionInterval(row, row);
                    table.scrollRectToVisible(table.getCellRect(row, 0, true));
                    break;
                }
            }
            switchDetailCard(DetailPanelController.EDITOR);
            detailCtrl.expandIfNeeded();
            detailCtrl.sourcePanel().showLine(finding.message(), finding.line());
        }

        private void notifyProwideLog(ImportBatch batch) {
            notifyFormatErrors(batch);
            if (batch.prowideLog.isEmpty()) return;
            String body = "<html>" + String.join("<br>", batch.prowideLog) + "</html>";
            NotificationPanel.Type type = batch.prowideLog.stream()
                .anyMatch(s -> s.startsWith("[SEVERE"))
                ? NotificationPanel.Type.ERROR : NotificationPanel.Type.WARNING;
            detailCtrl.notificationPanel().addNotification(type, tr("parser.log"), body);
            switchDetailCard(DetailPanelController.NOTIFICATIONS);
            detailCtrl.expandIfNeeded();
        }

        private void selectFirstRow() {
            if (lineItemPanel.getTable().getRowCount() > 0) {
                lineItemPanel.getTable().setRowSelectionInterval(0, 0);
                lineItemPanel.getTable().scrollRectToVisible(lineItemPanel.getTable().getCellRect(0, 0, true));
            }
        }

        void showAppendTextDialog() {
            AppendTextDialog.show(MtAnalyzeFrame.this, this::appendFromContent);
        }

        void switchDetailCard(String card) {
            deactivateComponents(DetailPanelController.INSPECTOR.equals(card));
            detailCtrl.showCard(card);
        }

        private void collapseDetailPanel() { detailCtrl.collapse(); }

        private void syncDetailMenuItems(boolean tagsActive, boolean compActive) {
            if (this != activeTab()) return;
            String card = detailCtrl.getActiveCard();
            if (menuNotifications != null) menuNotifications.setSelected(DetailPanelController.NOTIFICATIONS.equals(card));
            if (menuTags          != null) menuTags         .setSelected(tagsActive);
            if (menuSource        != null) menuSource       .setSelected(DetailPanelController.EDITOR.equals(card));
            if (menuComponents    != null) menuComponents   .setSelected(compActive);
            if (menuCompare       != null) menuCompare      .setSelected(DetailPanelController.COMPARE.equals(card));
        }

        private void deactivateComponents(boolean rebuildModel) {
            tagPanel.setComponentsButtonSelected(false);
            if (this == activeTab() && menuComponents != null) menuComponents.setSelected(false);
            if (!tagPanel.isComponentsMode()) return;
            if (rebuildModel) tagPanel.rebuildModel(false);
            detailCtrl.syncButtons();
        }

        void switchToComponents() {
            detailCtrl.showComponentsMode();
            if (this == activeTab()) {
                if (menuNotifications != null) menuNotifications.setSelected(false);
                if (menuTags          != null) menuTags         .setSelected(false);
                if (menuSource        != null) menuSource       .setSelected(false);
                if (menuCompare       != null) menuCompare      .setSelected(false);
                if (menuComponents    != null) menuComponents   .setSelected(true);
            }
            tagPanel.setComponentsButtonSelected(true);
            if (!tagPanel.isComponentsMode()) tagPanel.rebuildModel(true);
            detailCtrl.expandIfNeeded();
        }

        private void dispatchSingleLineItem(int modelRow) {
            LineItem entry = lineItemPanel.getLineItemForRow(modelRow);
            SwiftMessage msg = lineItemPanel.getMessageForRow(modelRow);
            if (entry == null || msg == null) { dispatchDeselect(); return; }
            for (LineItemListener l : selectionListeners) l.onSingleLineItem(entry, msg);
        }

        private void dispatchDeselect() {
            for (LineItemListener l : selectionListeners) l.onDeselect();
        }

        /**
         * Drops onto the line item table append to the current data instead of replacing it;
         * the tab is renamed after the dropped file (or the first one and the number of further files).
         */
        private void appendDroppedFiles(List<File> files) {
            // sequential stream: the files are appended in the order they were dropped
            List<File> appended = files.stream().filter(this::appendFile).collect(Collectors.toList());
            if (appended.isEmpty()) return;
            String name = appended.get(0).getName();
            updateTitle(appended.size() == 1 ? name : name + " +" + (appended.size() - 1));
        }

        /** Masks amounts, quantities, dates, times and references in all messages of this tab and reloads them. */
        private void maskAmounts() {
            List<SwiftMessage> msgs = new ArrayList<>(lineItemPanel.getLoadedMessages());
            if (msgs.isEmpty()) return;
            int answer = JOptionPane.showConfirmDialog(MtAnalyzeFrame.this,
                    tr("mask.confirm.message", messageCount(msgs.size())),
                    tr("mask.confirm.title"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) return;
            ImportBatch batch = RjeImporter.reparse(msgs,
                    text -> ReferenceMasker.mask(DateMasker.mask(AmountMasker.mask(text))), config.getMaxEntries());
            tagPanel.clear();
            lineItemPanel.loadBatch(batch.messages, batch.columnDefs);
            lineItemPanel.applyColumnPrefs();
            lineItemPanel.rebuildPositionTable();
            selectFirstRow();
            setStatus(tr("mask.status", messageCount(batch.totalParsed)));
            notifyBatchErrors(batch.errors);
            notifyProwideLog(batch);
        }

        void error(String msg) {
            setStatusText(msg);
            detailCtrl.notificationPanel().addNotification(NotificationPanel.Type.ERROR, ERROR_TITLE, msg);
        }

        void setStatus(String msg) { setStatusText(msg); }

        private void setStatusText(String msg) {
            statusText = msg;
            if (this == activeTab() && statusLabel != null) statusLabel.setText(msg);
        }

        void updateTitle(String newTitle) {
            title = newTitle;
            int idx = openTabs.indexOf(this);
            if (idx >= 0 && tabs != null) tabs.setTitleAt(idx, newTitle);
        }
    }
}
