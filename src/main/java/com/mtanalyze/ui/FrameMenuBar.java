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

import javax.swing.*;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;
import java.util.function.Consumer;

/**
 * Builds the application menu bar and returns the items the frame must reference at runtime.
 * All frame-specific logic stays in the {@link Callbacks} the caller provides;
 * this class only handles layout, wiring, and icon assignment.
 */
public final class FrameMenuBar {

    private static final String MT_HANDBOOK_URL =
        "https://www2.swift.com/knowledgecentre/products/Standards%20MT/publications";
    private static final String MARKET_PRACTICES_URL =
        "https://www.smpg.info/market-practices-and-documents-0";

    private FrameMenuBar() {}

    // -----------------------------------------------------------------------
    // Public output type – items the frame stores for runtime access
    // -----------------------------------------------------------------------

    public static final class Items {
        private final JMenuBar menuBar;
        private final JButton searchButton;
        private final JRadioButtonMenuItem menuNotifications;
        private final JRadioButtonMenuItem menuTags;
        private final JRadioButtonMenuItem menuSource;
        private final JRadioButtonMenuItem menuComponents;
        private final JRadioButtonMenuItem menuCompare;

        public Items(JMenuBar menuBar,
                JButton searchButton,
                JRadioButtonMenuItem menuNotifications,
                JRadioButtonMenuItem menuTags,
                JRadioButtonMenuItem menuSource,
                JRadioButtonMenuItem menuComponents,
                JRadioButtonMenuItem menuCompare) {
            this.menuBar = menuBar;
            this.searchButton = searchButton;
            this.menuNotifications = menuNotifications;
            this.menuTags = menuTags;
            this.menuSource = menuSource;
            this.menuComponents = menuComponents;
            this.menuCompare = menuCompare;
        }

        public JMenuBar menuBar() { return menuBar; }
        public JButton searchButton() { return searchButton; }
        public JRadioButtonMenuItem menuNotifications() { return menuNotifications; }
        public JRadioButtonMenuItem menuTags() { return menuTags; }
        public JRadioButtonMenuItem menuSource() { return menuSource; }
        public JRadioButtonMenuItem menuComponents() { return menuComponents; }
        public JRadioButtonMenuItem menuCompare() { return menuCompare; }
    }

    // -----------------------------------------------------------------------
    // Callbacks – everything the frame supplies
    // -----------------------------------------------------------------------

    public static final class FileActions {
        private final Runnable onNewTab;
        private final Runnable onOpenFile;
        private final Runnable onSaveTab;
        private final Runnable onCloseTab;

        public FileActions(Runnable onNewTab,
                Runnable onOpenFile,
                Runnable onSaveTab,
                Runnable onCloseTab) {
            this.onNewTab = onNewTab;
            this.onOpenFile = onOpenFile;
            this.onSaveTab = onSaveTab;
            this.onCloseTab = onCloseTab;
        }

        public Runnable onNewTab() { return onNewTab; }
        public Runnable onOpenFile() { return onOpenFile; }
        public Runnable onSaveTab() { return onSaveTab; }
        public Runnable onCloseTab() { return onCloseTab; }
    }

    public static final class AppActions {
        private final FileActions file;
        private final Runnable onShowSettings;
        private final Runnable onShowSearchPopup;
        private final Runnable onHelp;
        private final Runnable onAbout;

        public AppActions(FileActions file,
                Runnable onShowSettings,
                Runnable onShowSearchPopup,
                Runnable onHelp,
                Runnable onAbout) {
            this.file = file;
            this.onShowSettings = onShowSettings;
            this.onShowSearchPopup = onShowSearchPopup;
            this.onHelp = onHelp;
            this.onAbout = onAbout;
        }

        public FileActions file() { return file; }
        public Runnable onShowSettings() { return onShowSettings; }
        public Runnable onShowSearchPopup() { return onShowSearchPopup; }
        public Runnable onHelp() { return onHelp; }
        public Runnable onAbout() { return onAbout; }
    }

    public static final class ViewActions {
        private final Runnable onShowNotifications;
        private final Runnable onShowTags;
        private final Runnable onShowSource;
        private final Runnable onShowComponents;
        private final Runnable onShowCompare;

        public ViewActions(Runnable onShowNotifications,
                Runnable onShowTags,
                Runnable onShowSource,
                Runnable onShowComponents,
                Runnable onShowCompare) {
            this.onShowNotifications = onShowNotifications;
            this.onShowTags = onShowTags;
            this.onShowSource = onShowSource;
            this.onShowComponents = onShowComponents;
            this.onShowCompare = onShowCompare;
        }

        public Runnable onShowNotifications() { return onShowNotifications; }
        public Runnable onShowTags() { return onShowTags; }
        public Runnable onShowSource() { return onShowSource; }
        public Runnable onShowComponents() { return onShowComponents; }
        public Runnable onShowCompare() { return onShowCompare; }
    }

    public static final class Callbacks {
        private final AppActions app;
        private final Consumer<JMenu> populateEditMenu;
        private final ViewActions view;

        public Callbacks(AppActions app,
                Consumer<JMenu> populateEditMenu,
                ViewActions view) {
            this.app = app;
            this.populateEditMenu = populateEditMenu;
            this.view = view;
        }

        public AppActions app() { return app; }
        public Consumer<JMenu> populateEditMenu() { return populateEditMenu; }
        public ViewActions view() { return view; }
    }

    // -----------------------------------------------------------------------
    // Factory
    // -----------------------------------------------------------------------

    public static Items build(Callbacks cb) {

        // ── File menu ─────────────────────────────────────────────────────
        JMenu fileMenu = new JMenu(tr("menu.file"));

        JMenuItem newTabItem = item(tr("menu.new"), ToolbarIcons.menuNewTab(), "ctrl N", cb.app().file().onNewTab());

        JMenuItem openMtItem = item(tr("menu.open"), ToolbarIcons.menuImportFile(), "ctrl O", cb.app().file().onOpenFile());

        fileMenu.add(newTabItem);
        fileMenu.addSeparator();
        fileMenu.add(openMtItem);
        fileMenu.add(item(tr("menu.save"), ToolbarIcons.menuSave(), "ctrl S", cb.app().file().onSaveTab()));
        fileMenu.add(item(tr("menu.close"), ToolbarIcons.menuClose(), "ctrl W", cb.app().file().onCloseTab()));
        fileMenu.addSeparator();
        fileMenu.add(item(tr("menu.settings"), ToolbarIcons.menuSettings(), null, cb.app().onShowSettings()));
        fileMenu.addSeparator();
        fileMenu.add(item(tr("menu.exit"),        ToolbarIcons.menuExit(),     "ctrl Q", () -> System.exit(0)));

        // ── View menu ─────────────────────────────────────────────────────
        JRadioButtonMenuItem menuNotifications = new JRadioButtonMenuItem(tr("detail.notifications"));
        menuNotifications.setIcon(ToolbarIcons.notificationIcon());
        menuNotifications.setAccelerator(KeyStroke.getKeyStroke("ctrl 3"));
        menuNotifications.addActionListener(e -> cb.view().onShowNotifications().run());

        JRadioButtonMenuItem menuTags = new JRadioButtonMenuItem(tr("detail.tags"));
        menuTags.setIcon(ToolbarIcons.tagsIcon());
        menuTags.setAccelerator(KeyStroke.getKeyStroke("ctrl 4"));
        menuTags.addActionListener(e -> cb.view().onShowTags().run());

        JRadioButtonMenuItem menuSource = new JRadioButtonMenuItem(tr("detail.source"));
        menuSource.setIcon(ToolbarIcons.sourceIcon());
        menuSource.setAccelerator(KeyStroke.getKeyStroke("ctrl 5"));
        menuSource.addActionListener(e -> cb.view().onShowSource().run());

        JRadioButtonMenuItem menuComponents = new JRadioButtonMenuItem(tr("detail.components"));
        menuComponents.setIcon(ToolbarIcons.splitValues());
        menuComponents.setAccelerator(KeyStroke.getKeyStroke("ctrl 6"));
        menuComponents.addActionListener(e -> cb.view().onShowComponents().run());

        JRadioButtonMenuItem menuCompare = new JRadioButtonMenuItem(tr("detail.diff"));
        menuCompare.setIcon(ToolbarIcons.diffIcon());
        menuCompare.setAccelerator(KeyStroke.getKeyStroke("ctrl 7"));
        menuCompare.addActionListener(e -> cb.view().onShowCompare().run());

        ButtonGroup detailViewGroup = new ButtonGroup();
        detailViewGroup.add(menuNotifications);
        detailViewGroup.add(menuTags);
        detailViewGroup.add(menuComponents);
        detailViewGroup.add(menuSource);
        detailViewGroup.add(menuCompare);
        menuTags.setSelected(true);

        JMenu viewMenu = new JMenu(tr("menu.view"));
        viewMenu.add(menuNotifications);
        viewMenu.add(menuTags);
        viewMenu.add(menuComponents);
        viewMenu.add(menuSource);
        viewMenu.add(menuCompare);

        // ── Help menu ─────────────────────────────────────────────────────
        JMenuItem helpItem = new JMenuItem(tr("menu.helpItem"), ToolbarIcons.menuHelp());
        helpItem.setAccelerator(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F1, 0));
        helpItem.addActionListener(e -> cb.app().onHelp().run());

        JMenu helpMenu = new JMenu(tr("menu.help"));
        helpMenu.add(helpItem);
        helpMenu.add(item(tr("menu.mtHandbook"), null, null, () -> browse(MT_HANDBOOK_URL)));
        helpMenu.add(item(tr("menu.marketPractices"), null, null, () -> browse(MARKET_PRACTICES_URL)));
        helpMenu.addSeparator();
        helpMenu.add(item(tr("menu.about"), ToolbarIcons.menuAbout(), null, cb.app().onAbout()));

        // ── Assemble bar ──────────────────────────────────────────────────
        JMenuBar menuBar = new JMenuBar();
        menuBar.add(fileMenu);
        menuBar.add(buildEditMenu(cb.populateEditMenu()));
        menuBar.add(viewMenu);
        menuBar.add(helpMenu);

        menuBar.add(Box.createHorizontalGlue());

        JButton searchBtn = FrameLayout.makeNavButton(ToolbarIcons.search(), tr("menu.search.tooltip"));
        searchBtn.addActionListener(e -> cb.app().onShowSearchPopup().run());
        JButton settingsBtn = FrameLayout.makeNavButton(ToolbarIcons.settings(), tr("menu.settings.tooltip"));
        settingsBtn.addActionListener(e -> cb.app().onShowSettings().run());
        menuBar.add(searchBtn);
        menuBar.add(settingsBtn);

        return new Items(menuBar,
            searchBtn,
            menuNotifications, menuTags, menuSource, menuComponents, menuCompare);
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static JMenu buildEditMenu(Consumer<JMenu> populate) {
        JMenu menu = new JMenu(tr("menu.edit"));
        menu.addMenuListener(new MenuListener() {
            @Override public void menuSelected(MenuEvent e) { menu.removeAll(); populate.accept(menu); }
            @Override public void menuDeselected(MenuEvent e) { /* nothing to do on deselect */ }
            @Override public void menuCanceled(MenuEvent e)   { /* nothing to do on cancel */ }
        });
        return menu;
    }

    private static void browse(String url) {
        try {
            java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(null, ex.getMessage());
        }
    }

    private static JMenuItem item(String text, Icon icon, String accel, Runnable action) {
        JMenuItem i = new JMenuItem(text, icon);
        if (accel != null) i.setAccelerator(KeyStroke.getKeyStroke(accel));
        i.addActionListener(e -> action.run());
        return i;
    }
}