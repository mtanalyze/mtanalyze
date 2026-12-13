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

import com.mtanalyze.config.CopyFormat;
import com.mtanalyze.parser.HintDictionary;
import com.mtanalyze.ui.view.DiffPanel;
import com.mtanalyze.ui.view.NotificationPanel;
import com.mtanalyze.ui.view.SourcePanel;
import com.mtanalyze.ui.view.TagView;

import javax.swing.*;
import java.awt.*;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

class DetailPanelController {

    static final String INSPECTOR     = "inspector";
    static final String EDITOR        = "editor";
    static final String NOTIFICATIONS = "notifications";
    static final String COMPARE       = "compare";

    private static final int    MIN_WIDTH           = 380;
    private static final String LABEL_NOTIFICATIONS = tr("detail.notifications");
    private static final String LABEL_SOURCE        = tr("detail.source");

    private final TagView                    tagPanel;
    private final BiConsumer<Boolean,Boolean> onMenuSync;
    private final DiffPanel                  diffPanel;

    private boolean collapsed  = false;
    private String  activeCard = INSPECTOR;

    private CardLayout         cardLayout;
    private JPanel             cardPanel;
    private SourcePanel        sourcePanel;
    private NotificationPanel  notificationPanel;

    private ToolWindowButton notifBtn;
    private ToolWindowButton tagBtn;
    private ToolWindowButton editorBtn;
    private ToolWindowButton compareBtn;

    private JSplitPane split;

    DetailPanelController(TagView tagPanel, BiConsumer<Boolean, Boolean> onMenuSync,
                          HintDictionary dict, Supplier<CopyFormat> copyFormat) {
        this.tagPanel    = tagPanel;
        this.diffPanel   = new DiffPanel(dict, copyFormat);
        this.onMenuSync  = onMenuSync;
    }

    // -----------------------------------------------------------------------
    // Build
    // -----------------------------------------------------------------------

    JPanel buildCardPanel() {
        cardLayout = new CardLayout();
        cardPanel  = new JPanel(cardLayout);
        cardPanel.setMinimumSize(new Dimension(MIN_WIDTH, 0));

        sourcePanel = new SourcePanel();

        notificationPanel = new NotificationPanel();
        notificationPanel.setMinimumSize(new Dimension(MIN_WIDTH, 0));
        notificationPanel.setOnAdded(() -> {
            if (notifBtn != null) notifBtn.setBadge(true);
        });

        cardPanel.add(tagPanel,    INSPECTOR);
        cardPanel.add(sourcePanel, EDITOR);
        cardPanel.add(FrameLayout.withHeaderButtons(notificationPanel,
                notificationPanel.getClearAllButton()), NOTIFICATIONS);
        cardPanel.add(diffPanel, COMPARE);
        return cardPanel;
    }

    JPanel buildDetailBar() {
        notifBtn   = new ToolWindowButton(LABEL_NOTIFICATIONS, ToolbarIcons.notificationIcon());
        tagBtn     = new ToolWindowButton(tr("detail.tags"),              ToolbarIcons.tagsIcon());
        editorBtn  = new ToolWindowButton(LABEL_SOURCE,        ToolbarIcons.sourceIcon());
        compareBtn = new ToolWindowButton(tr("detail.diff"),      ToolbarIcons.diffIcon());
        notifBtn  .setSelected(false);
        tagBtn    .setSelected(false);
        editorBtn .setSelected(false);

        notifBtn.addActionListener(e -> {
            if (notifBtn.isSelected()) showCard(NOTIFICATIONS);
            else collapse();
        });
        tagBtn.addActionListener(e -> {
            if (tagBtn.isSelected()) showCard(INSPECTOR);
            else { editorBtn.setSelected(false); collapse(); }
        });
        editorBtn.addActionListener(e -> {
            if (editorBtn.isSelected()) showCard(EDITOR);
            else { tagBtn.setSelected(false); collapse(); }
        });

        compareBtn.setSelected(false);
        compareBtn.addActionListener(e -> {
            if (compareBtn.isSelected()) showCard(COMPARE);
            else collapse();
        });

        FrameToolbars.styleDetailButton(editorBtn);
        return FrameToolbars.buildDetailRight(FrameToolbars.separatorBorder(true),
                notifBtn, tagBtn, tagPanel.componentsToggle(), editorBtn, compareBtn);
    }

    void setSplit(JSplitPane split) { this.split = split; }

    // -----------------------------------------------------------------------
    // State transitions
    // -----------------------------------------------------------------------

    void showCard(String card) {
        if (INSPECTOR.equals(card) && tagPanel.isComponentsMode()) {
            tagPanel.rebuildModel(false);
        }
        activeCard = card;
        updateTwButtons(card);
        if (cardLayout != null && cardPanel != null) cardLayout.show(cardPanel, card);
        syncTwButtons();
        if (collapsed) toggle();
    }

    void syncButtons() { syncTwButtons(); }

    void showComponentsMode() {
        activeCard = INSPECTOR;
        if (tagBtn     != null) tagBtn    .setSelected(false);
        if (editorBtn  != null) editorBtn .setSelected(false);
        if (notifBtn   != null) notifBtn  .setSelected(false);
        if (compareBtn != null) compareBtn.setSelected(false);
        if (cardLayout != null && cardPanel != null) cardLayout.show(cardPanel, INSPECTOR);
    }

    void toggle() {
        if (collapsed) {
            split.getRightComponent().setMinimumSize(new Dimension(MIN_WIDTH, 0));
            int target = (int) (split.getWidth() * 0.65);
            SwingUtilities.invokeLater(() -> split.setDividerLocation(target));
            collapsed = false;
        } else {
            split.getRightComponent().setMinimumSize(new Dimension(0, 0));
            SwingUtilities.invokeLater(() ->
                split.setDividerLocation(split.getWidth() - split.getDividerSize()));
            collapsed = true;
        }
        syncTwButtons();
    }

    void collapse()       { if (!collapsed) toggle(); }
    void expandIfNeeded() { if ( collapsed) toggle(); }

    String  getActiveCard() { return activeCard; }

    NotificationPanel notificationPanel() { return notificationPanel; }
    SourcePanel       sourcePanel()       { return sourcePanel; }
    DiffPanel         diffPanel()         { return diffPanel; }

    // -----------------------------------------------------------------------

    private void updateTwButtons(String card) {
        if (tagBtn     != null) tagBtn    .setSelected(INSPECTOR.equals(card));
        if (editorBtn  != null) editorBtn .setSelected(EDITOR.equals(card));
        if (compareBtn != null) compareBtn.setSelected(COMPARE.equals(card));
        if (notifBtn   != null) {
            notifBtn.setSelected(NOTIFICATIONS.equals(card));
            if (NOTIFICATIONS.equals(card)) notifBtn.setBadge(false);
        }
    }

    private void syncTwButtons() {
        if (tagBtn == null) return;
        boolean expanded    = !collapsed;
        boolean isInspector = INSPECTOR.equals(activeCard);
        boolean tagsActive  = isInspector && !tagPanel.isComponentsMode();
        boolean compActive  = isInspector && tagPanel.isComponentsMode();
        tagBtn.setSelected(expanded && tagsActive);
        if (editorBtn  != null) editorBtn .setSelected(expanded && EDITOR.equals(activeCard));
        tagPanel.setComponentsButtonSelected(expanded && compActive);
        if (compareBtn != null) compareBtn.setSelected(expanded && COMPARE.equals(activeCard));
        if (notifBtn   != null) notifBtn  .setSelected(expanded && NOTIFICATIONS.equals(activeCard));
        onMenuSync.accept(tagsActive, compActive);
    }
}