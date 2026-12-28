package org.ironsight.wpplugin.macromachine.Gui;

import static org.ironsight.wpplugin.macromachine.i18n.Texts.tr;

import java.awt.Color;
import java.awt.Font;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.border.EmptyBorder;
import org.ironsight.wpplugin.macromachine.Layers.PathBuilder.LucideIcons;
import org.ironsight.wpplugin.macromachine.i18n.Fonts;
import org.ironsight.wpplugin.macromachine.i18n.Texts;

/**
 * The gear at the top right of every tool, with the plugin's settings: its
 * language.
 */
public final class SettingsButton
{
    public static final String NAME = "MacroMachine.Settings";

    private SettingsButton() {
    }

    /**
     * @param languageChanged
     *            tells the user that the language changes with the next start
     */
    public static JButton create(Color icon, Runnable languageChanged) {
        var button = new JButton(LucideIcons.icon("settings", 16, icon));
        button.setName(NAME);
        button.setToolTipText(tr("settings.tooltip"));
        button.setFocusable(false);
        button.addActionListener(event -> {
            var menu = menu(languageChanged);
            menu.show(button, button.getWidth() - menu.getPreferredSize().width, button.getHeight());
        });
        return button;
    }

    static JPopupMenu menu(Runnable languageChanged) {
        var menu = new JPopupMenu();
        var heading = new JLabel(tr("settings.language"));
        heading.setBorder(new EmptyBorder(2, 12, 4, 12));
        menu.add(heading);
        var group = new ButtonGroup();
        for (Texts.Language language : Texts.Language.values()) {
            var item = new JRadioButtonMenuItem(language.title(), language == Texts.choice()) {
                /** Each language in its own letters. */
                @Override
                public void setFont(Font font) {
                    super.setFont(font == null || language.locale() == null
                            ? font
                            : Fonts.showing(language.title(), language.locale(), font.getFamily(), font.getStyle(),
                                    font.getSize()));
                }
            };
            item.setName(NAME + ".Language." + language.name());
            item.addActionListener(event -> {
                Texts.choose(language);
                languageChanged.run();
            });
            group.add(item);
            menu.add(item);
        }
        return OverlayStyle.popup(menu);
    }
}
