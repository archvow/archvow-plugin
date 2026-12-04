package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.swing.*;
import javax.swing.event.HyperlinkEvent;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.7.2 (archvow 3.7.2): a brief section's files (images, PDFs), the same as VS Code's page. A file shows as a link
 * (its name and kind; "· changed", "· missing") whose menu offers Open and Remove…; "Add file…" opens an area in place,
 * under the line it was clicked on (the Briefs page, the component's "Drawn from", the feature's brief): the file
 * (Browse…), the section when it is not given, what happens, the personal-data line, Add / Cancel. Remove… asks in
 * place too. archvow writes (brief attach, brief detach): the plugin only runs it. Plain Java, tested headless
 * (BriefFilesRegression); the panel is its {@link Host}.
 */
final class ArchvowAttach {
    interface Host {
        boolean french();
        /** The image or PDF chosen, or null. */
        String browse();
        /** archvow brief attach; the host calls {@link #done()} or {@link #failed(String)}. */
        void attach(String ref, String file);
        /** archvow brief detach; the same. */
        void detach(String ref, String path);
        void openFile(String path);
        void redraw();
        /** The sections of a brief (archvow brief show; "" for a brief without any). */
        default List<String> sections(String brief) { return List.of(""); }
    }

    static final String LINK = "archvow-attach:";
    private static final String MUTED = "#6B7280";
    private static final String WARN = "#B0761A";
    private static final String BAD = "#C9302C";

    private final Host host;
    private String key = "";
    private String brief = "";
    private String section = "";
    private String file = "";
    private String removeRef = "";
    private String removePath = "";
    private String error = "";

    ArchvowAttach(Host host) { this.host = host; }

    /** A link of this class: handled (true), or not one of its own. */
    boolean handle(String link, HyperlinkEvent event, Component pane) {
        if (link == null || !link.startsWith(LINK)) return false;
        String[] p = link.substring(LINK.length()).split("\\|", -1);
        for (int i = 0; i < p.length; i++) p[i] = URLDecoder.decode(p[i], StandardCharsets.UTF_8);
        switch (p[0]) {
            case "open" -> {
                boolean same = key.equals(p[1]);
                clear();
                if (!same) { key = p[1]; brief = p[2]; section = p[3]; }
            }
            case "section" -> section = p[1];
            case "browse" -> { String chosen = host.browse(); if (chosen != null) file = chosen; error = ""; }
            case "add" -> { if (!file.isBlank()) host.attach(p[1], file); return true; }
            case "cancel" -> clear();
            case "file" -> { menu(p[1], p[2], event, pane); return true; }
            case "remove" -> { host.detach(p[1], p[2]); return true; }
            default -> { return true; }
        }
        host.redraw();
        return true;
    }

    /** archvow did it: the area closes. */
    void done() { clear(); host.redraw(); }

    /** archvow refused: its first line, in the area. */
    void failed(String message) {
        String text = message == null ? "" : message.strip();
        error = text.contains("\n") ? text.substring(0, text.indexOf('\n')) : text;
        host.redraw();
    }

    String file() { return file; }

    private void clear() { key = ""; brief = ""; section = ""; file = ""; removeRef = ""; removePath = ""; error = ""; }

    private void menu(String ref, String path, HyperlinkEvent event, Component pane) {
        boolean fr = host.french();
        if (GraphicsEnvironment.isHeadless() || pane == null) { removeRef = ref; removePath = path; host.redraw(); return; }
        JPopupMenu menu = new JPopupMenu();
        JMenuItem open = new JMenuItem(fr ? "Ouvrir" : "Open");
        open.addActionListener(e -> host.openFile(path));
        JMenuItem remove = new JMenuItem(fr ? "Retirer…" : "Remove…");
        remove.addActionListener(e -> { clear(); removeRef = ref; removePath = path; host.redraw(); });
        menu.add(open);
        menu.add(remove);
        Point at = event != null && event.getInputEvent() instanceof MouseEvent m ? m.getPoint() : new Point(0, pane.getHeight() / 2);
        menu.show(pane, at.x, at.y);
    }

    /** 1.7.3: "Add file…" for a component or a feature without a brief (archvow writes it): the target is its name. */
    String addLinkNoBrief(String place, String target) {
        return " <a href='" + LINK + "open|" + enc(place) + "|" + enc(target) + "|'>" + (host.french() ? "Ajouter un fichier…" : "Add file…") + "</a>";
    }

    /** "Add file…" on a line: opens the area for that place (closes it when it is open there). */
    String addLink(String place, String briefFile, String firstSection) {
        if (!briefFile.endsWith(".md")) return "";
        return " &nbsp;<a href='" + LINK + "open|" + enc(place) + "|" + enc(briefFile) + "|" + enc(firstSection) + "'>"
            + (host.french() ? "Ajouter un fichier…" : "Add file…") + "</a>";
    }

    /**
     * The area, when it is open for {@code place}: the file, the section ({@code fixed} null: a pick among
     * {@code sections}), what happens, the personal-data line, Add / Cancel.
     */
    String area(String place, String briefFile, List<String> sections, String fixed, boolean forComponent) {
        return area(place, briefFile, sections, fixed, forComponent, false);
    }

    /** {@code noBrief}: {@code briefFile} is a component's id or a feature's name, whose brief archvow writes (1.7.3). */
    String area(String place, String briefFile, List<String> sections, String fixed, boolean forComponent, boolean noBrief) {
        if (!key.equals(place)) return "";
        boolean fr = host.french();
        String chosen = fixed != null ? fixed : section;
        StringBuilder out = new StringBuilder("<table cellpadding='3' style='margin:4px 0 6px 12px'>");
        String name = file.isBlank() ? "" : file.replace('\\', '/').substring(file.replace('\\', '/').lastIndexOf('/') + 1);
        out.append("<tr><td style='color:").append(MUTED).append("'>").append(fr ? "Fichier" : "File").append("</td><td>")
            .append(file.isBlank() ? "<span style='color:" + MUTED + "'>" + (fr ? "aucun fichier choisi" : "no file chosen") + "</span>" : esc(file))
            .append(" &nbsp;<a href='").append(LINK).append("browse'>").append(fr ? "Parcourir…" : "Browse…").append("</a></td></tr>");
        if (fixed == null) {
            out.append("<tr><td style='color:").append(MUTED).append("'>").append(fr ? "Pour la section" : "For section").append("</td><td>");
            for (String s : sections) {
                String label = s.isEmpty() ? (fr ? "(tout le fichier)" : "(the whole file)") : "#" + s;
                out.append(s.equals(chosen) ? "<b>[" + esc(label) + "]</b>" : "<a href='" + LINK + "section|" + enc(s) + "'>" + esc(label) + "</a>")
                    .append(" &nbsp;");
            }
            out.append("</td></tr>");
        }
        String dest = briefFile.replaceAll("\\.md$", "") + "/" + (name.isBlank() ? "…" : name);
        String under = chosen.isEmpty() ? (fr ? "la fin" : "the end") : "#" + chosen;
        String kinds = fr ? " Images, PDF, Word, Excel, PowerPoint, ou un .txt ou .md (un brief à part entière), 10 Mo au plus."
            : " Images, PDF, Word, Excel, PowerPoint, or a .txt or .md (a brief of its own), up to 10 MB.";
        String said = noBrief && forComponent ? (fr
                ? "Pas encore de brief : archvow ajoute une section ## " + briefFile + " au brief de sa fonctionnalité (ou crée briefs/<fonctionnalité>.md), copie le fichier à côté, l'y lie et en tire " + briefFile + ". L'IA le reçoit avec les tâches de ce composant."
                : "No brief yet: archvow adds a section ## " + briefFile + " to its feature's brief (or creates briefs/<feature>.md), copies the file next to it, links it there and draws " + briefFile + " from it. The AI gets it with this component's tasks.")
            : noBrief ? (fr
                ? "Pas encore de brief : archvow crée briefs/" + briefFile + ".md avec # " + briefFile + ", copie le fichier à côté, le lie sous le titre et en fait le brief de la fonctionnalité. L'IA le reçoit avec la tâche de chaque composant de " + briefFile + "."
                : "No brief yet: archvow creates briefs/" + briefFile + ".md with # " + briefFile + ", copies the file next to it, links it under the heading and makes it the feature's brief. The AI gets it with the task of every component of " + briefFile + ".")
            : fr ? "Copié dans " + dest + " et lié sous " + under + " de " + briefFile + ". L'IA le reçoit avec cette section"
                + (forComponent ? ", et avec les tâches de ce composant" : "") + "."
            : "Copied to " + dest + " and linked under " + under + " of " + briefFile + ". The AI gets it with that section"
                + (forComponent ? ", and with this component's tasks" : "") + ".";
        out.append("<tr><td></td><td style='color:").append(MUTED).append("'>").append(esc(said + kinds)).append("</td></tr>");
        out.append("<tr><td></td><td style='color:").append(WARN).append("'>").append(esc(fr
            ? "archvow ne peut pas regarder dans les images, les PDF ou les fichiers Office s'il y a de vraies données personnelles : n'ajoute que des fichiers anonymisés."
            : "archvow cannot look inside images, PDFs or Office files for real personal data: add only anonymised ones.")).append("</td></tr>");
        if (!error.isBlank()) out.append("<tr><td></td><td style='color:").append(BAD).append("'>").append(esc(error)).append("</td></tr>");
        String ref = briefFile + (chosen.isEmpty() ? "" : "#" + chosen);
        out.append("<tr><td></td><td>").append(file.isBlank() ? "<span style='color:" + MUTED + "'>" + (fr ? "Ajouter" : "Add") + "</span>"
                : "<a href='" + LINK + "add|" + enc(ref) + "'><b>" + (fr ? "Ajouter" : "Add") + "</b></a>")
            .append(" &nbsp; <a href='").append(LINK).append("cancel'>").append(fr ? "Annuler" : "Cancel").append("</a></td></tr></table>");
        return out.toString();
    }

    List<String> sections(String briefFile) { return host.sections(briefFile); }

    /** A section's files as links (name, kind, "· changed" when {@code used}, "· missing"), and Remove… asked in place. */
    String chips(JsonArray files, String ref, boolean used) {
        if (files == null || files.isEmpty()) return "";
        boolean fr = host.french();
        List<String> out = new ArrayList<>();
        StringBuilder asking = new StringBuilder();
        for (JsonElement e : files) {
            if (!(e instanceof JsonObject f)) continue;
            String path = ArchvowGrammar.str(f, "path");
            String section = ArchvowGrammar.str(f, "section");  // a feature's files: each with its section
            String own = f.has("section") && !section.isEmpty() ? ref + "#" + section : ref;
            boolean missing = f.has("missing") && f.get("missing").getAsBoolean();
            boolean changed = used && f.has("changed") && f.get("changed").getAsBoolean();
            String note = missing ? (fr ? " · absent" : " · missing") : changed ? (fr ? " · changé" : " · changed") : "";
            out.add("<a href='" + LINK + "file|" + enc(own) + "|" + enc(path) + "'>" + esc(path.substring(path.lastIndexOf('/') + 1)) + "</a>"
                + " <span style='color:" + MUTED + "'>" + esc(ArchvowGrammar.str(f, "kind").isEmpty() ? ArchvowFormFiles.kind(path) : ArchvowGrammar.str(f, "kind")) + "</span>"
                + (note.isEmpty() ? "" : "<span style='color:" + WARN + "'>" + note + "</span>"));
            if (own.equals(removeRef) && path.equals(removePath)) asking.append("<div style='margin:4px 0 4px 12px'>")
                .append(esc(fr ? "Retirer " + path + " de " + own + " ? Son lien part, et le fichier quand plus rien dans le brief ne le cite. Ce qui est tiré de la section change (ARCH039)."
                    : "Take " + path + " out of " + own + "? Its link goes, and the file once nothing in the brief links it. What is drawn from the section changes (ARCH039)."))
                .append(error.isBlank() ? "" : "<br><span style='color:" + BAD + "'>" + esc(error) + "</span>")
                .append(" &nbsp;<a href='").append(LINK).append("remove|").append(enc(own)).append("|").append(enc(path)).append("'><b>")
                .append(fr ? "Retirer" : "Remove").append("</b></a> &nbsp;<a href='").append(LINK).append("cancel'>")
                .append(fr ? "Annuler" : "Cancel").append("</a></div>");
        }
        return String.join(" &nbsp;·&nbsp; ", out) + asking;
    }

    private static String enc(String text) { return URLEncoder.encode(text == null ? "" : text, StandardCharsets.UTF_8); }

    private static String esc(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;");
    }
}
