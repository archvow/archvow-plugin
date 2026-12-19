package org.archvow.idea;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Readable, selectable command results. Raw JSON is deliberately a secondary view:
 * this renders the ACTUAL values supplied by Archvow, never synthesized .vow text.
 * Uses Swing's modest HTML 3.2 subset (tables, bgcolor, font colors) rather than
 * modern CSS that JEditorPane does not reliably support.
 */
final class ArchvowResultFormatter {
    private ArchvowResultFormatter() { }

    private record Palette(String bg, String foreground, String muted, String line,
                           String raised, String good, String warn, String bad, String blue) {
        static Palette of(boolean dark) {
            return dark
                ? new Palette("#2B3039", "#E0E6EF", "#AAB6C6", "#48505C", "#363D47",
                              "#80DFAC", "#F2C46A", "#FF909D", "#83B9FF")
                : new Palette("#FFFFFF", "#253247", "#596B80", "#D9E1EB", "#F3F6FA",
                              "#13814F", "#A86B15", "#B82646", "#235FA9");
        }
    }

    static final String CHECK_COMP = "archvow-check-comp:";
    static final String CHECK_FIX = "archvow-check-fix:";
    static final String CHECK_FILE = "archvow-check-file:";
    static final String CHECK_RULE = "archvow-check-rule:";

    record CheckCompLink(String component, int view) {}
    record CheckFixLink(String command, java.util.Map<String, String> values) {}
    record CheckFileLink(String path, int line) {}

    static CheckCompLink checkCompOf(String href) {
        if (href == null || !href.startsWith(CHECK_COMP)) return null;
        String[] parts = href.substring(CHECK_COMP.length()).split("\\|", 2);
        String comp = java.net.URLDecoder.decode(parts[0], java.nio.charset.StandardCharsets.UTF_8);
        int view = -1;
        if (parts.length > 1) try { view = Integer.parseInt(parts[1]); } catch (NumberFormatException ignored) {}
        return comp.isBlank() ? null : new CheckCompLink(comp, view);
    }

    static CheckFixLink checkFixOf(String href) {
        if (href == null || !href.startsWith(CHECK_FIX)) return null;
        String[] parts = href.substring(CHECK_FIX.length()).split("\\|", 2);
        String cmd = java.net.URLDecoder.decode(parts[0], java.nio.charset.StandardCharsets.UTF_8);
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        if (parts.length > 1 && !parts[1].isBlank()) {
            try {
                JsonElement el = JsonParser.parseString(java.net.URLDecoder.decode(parts[1], java.nio.charset.StandardCharsets.UTF_8));
                if (el.isJsonObject()) {
                    for (var e : el.getAsJsonObject().entrySet())
                        if (e.getValue().isJsonPrimitive()) values.put(e.getKey(), e.getValue().getAsString());
                }
            } catch (RuntimeException ignored) {}
        }
        return cmd.isBlank() ? null : new CheckFixLink(cmd, values);
    }

    static CheckFileLink checkFileOf(String href) {
        if (href == null || !href.startsWith(CHECK_FILE)) return null;
        String[] parts = href.substring(CHECK_FILE.length()).split("\\|", 2);
        String path = java.net.URLDecoder.decode(parts[0], java.nio.charset.StandardCharsets.UTF_8);
        int line = 0;
        if (parts.length > 1) try { line = Integer.parseInt(parts[1]); } catch (NumberFormatException ignored) {}
        return path.isBlank() ? null : new CheckFileLink(path, line);
    }

    static String checkRuleOf(String href) {
        if (href == null || !href.startsWith(CHECK_RULE)) return "";
        return java.net.URLDecoder.decode(href.substring(CHECK_RULE.length()), java.nio.charset.StandardCharsets.UTF_8);
    }

    /** 1.7.5 + 0060: 1-click undo link on a successful `dependency allow` result card. */
    static final String DEP_DISALLOW = "archvow-dep-disallow:";
    private static final java.util.regex.Pattern DEP_ALLOW_ARGS =
        java.util.regex.Pattern.compile("^(?:archvow\\s+)?dependency\\s+allow\\s+([A-Za-z0-9][A-Za-z0-9._-]*)");

    static String depDisallowOf(String href) {
        if (href == null || !href.startsWith(DEP_DISALLOW)) return "";
        return java.net.URLDecoder.decode(href.substring(DEP_DISALLOW.length()), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String enc(String s) {
        return java.net.URLEncoder.encode(s == null ? "" : s, java.nio.charset.StandardCharsets.UTF_8);
    }

    static String render(String label, int exitCode, String output, boolean cancelled,
                         String arguments, boolean french, boolean dark) {
        return render(label, exitCode, output, cancelled, arguments, french, dark, null, "");
    }

    static String render(String label, int exitCode, String output, boolean cancelled,
                         String arguments, boolean french, boolean dark, java.util.Set<String> knownComponents) {
        return render(label, exitCode, output, cancelled, arguments, french, dark, knownComponents, "");
    }

    static String render(String label, int exitCode, String output, boolean cancelled,
                         String arguments, boolean french, boolean dark, java.util.Set<String> knownComponents, String role) {
        String raw = output == null ? "" : output.strip();
        Palette p = Palette.of(dark);
        String key = label == null ? "" : label.toLowerCase(Locale.ROOT).strip();
        JsonElement parsed = parseResult(raw);
        StringBuilder out = begin(p);
        boolean reported = false;
        if (!cancelled && key.equals("prompt") && !raw.isBlank() && exitCode == 0) {
            prompt(out, raw, p, french);
            reported = true;
        }
        if (!cancelled && !reported && parsed != null) {
            if (isCheck(key) && parsed.isJsonObject() && parsed.getAsJsonObject().has("violations")) {
                check(out, parsed.getAsJsonObject(), p, french, key, knownComponents, role);
                reported = true;
            } else if (key.startsWith("audit") && parsed.isJsonArray()) {
                audit(out, parsed.getAsJsonArray(), p, french);
                reported = true;
            } else if (key.startsWith("doctor") && parsed.isJsonArray()) {
                doctor(out, parsed.getAsJsonArray(), p, french);
                reported = true;
            } else if (key.startsWith("next") && (parsed.isJsonArray() || parsed.isJsonObject())) {
                next(out, parsed, p, french);
                reported = true;
            } else if (key.equals("try") && parsed.isJsonObject() && parsed.getAsJsonObject().has("changes")) {
                tryResult(out, parsed.getAsJsonObject(), p, french);
                reported = true;
            } else if (key.equals("catalog") && parsed.isJsonObject()) {
                catalog(out, parsed.getAsJsonObject(), p, french);
                reported = true;
            }
        }
        // init --dry-run and --undo print their own lists (1.5.0): shown as archvow writes them
        if (!reported && key.equals("init") && parsed == null && exitCode == 0 && !cancelled
            && !java.util.regex.Pattern.compile("archvow init --(dry-run|undo)").matcher(raw).find()) {
            init(out, raw, p, french);
            reported = true;
        }
        if (!reported) {
            boolean success = exitCode == 0 && !cancelled;
            String state = success ? tr(french, "Completed", "Terminé")
                : cancelled ? tr(french, "Cancelled or timed out", "Annulée ou délai dépassé")
                : tr(french, "Command failed", "Échec de la commande");
            heading(out, p, state + " · " + (label == null ? "Archvow" : label), success ? p.good : p.bad);
            if (raw.isEmpty()) {
                paragraph(out, tr(french, success ? "No output: the command succeeded without a message."
                    : "No output available. Check Python settings and the IDE log.",
                    success ? "Aucune sortie : la commande a réussi sans message."
                    : "Aucune sortie disponible. Vérifie la configuration Python et le journal de l'IDE."), p.muted);
            } else {
                String tip = advice(raw, french);
                if (!tip.isEmpty()) paragraph(out, tip, p.bad);
                if (parsed != null && (parsed.isJsonArray() || parsed.isJsonObject())) {
                    // Other JSON-returning commands still use a compact tree of human-readable values.
                    generic(out, parsed, p, french);
                } else if (raw.contains("\n")) {
                    // lines keep their lines (1.5.0: init --undo's list ran into one paragraph), as VS Code's Output
                    out.append("<pre style='white-space:pre-wrap;font-family:monospace;margin:8px 0;color:")
                        .append(p.foreground).append("'>").append(esc(cut(raw, 16000))).append("</pre>");
                } else paragraph(out, cut(raw, 16000), p.foreground);
            }
        }
        if (!cancelled && exitCode == 0 && arguments != null) {
            java.util.regex.Matcher depAllow = DEP_ALLOW_ARGS.matcher(arguments.strip());
            if (depAllow.find()) {
                String pkg = depAllow.group(1);
                String lbl = french ? "Erreur ? Retirer « " + pkg + " »…" : "Made a mistake? Disallow '" + pkg + "'…";
                out.append("<p style='margin:6px 0'><a href='").append(DEP_DISALLOW).append(enc(pkg))
                    .append("'>").append(esc(lbl)).append("</a></p>");
            }
        }
        String body = out.toString();
        String trailingSpacer = spacer(6);
        if (body.endsWith(trailingSpacer)) out.setLength(out.length() - trailingSpacer.length());
        out.append("<table id='av-footer' width='100%' cellspacing='0' cellpadding='0' border='0'>")
            .append("<tr><td style='padding:3px 2px 0;'><small><font color='").append(p.muted).append("'>")
            .append(tr(french, "Exit code: ", "Code retour : ")).append(exitCode)
            .append(" &nbsp;·&nbsp; ")
            .append(tr(french, "Original output available via 'Raw output'", "Sortie originale accessible via « Sortie brute »"))
            .append("</font></small></td></tr></table>");
        return out.append("</body></html>").toString();
    }

    /** 0037: extract the plain text of the top av-heading-* table so the outer result header shows it once. */
    static String extractHeading(String html) {
        if (html == null || html.isEmpty()) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "<table id='av-heading-[^']+'[\\s\\S]*?</table>").matcher(html);
        if (!m.find()) return "";
        String plain = m.group().replaceAll("<[^>]+>", " ")
            .replace("&#9670;", "").replace("&nbsp;", " ")
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'")
            .replaceAll("\\s+", " ").trim();
        return plain;
    }

    /** 0037: strip the redundant inner av-heading-* table (and its spacer) once promoted to the card header. */
    static String stripHeading(String html) {
        if (html == null || html.isEmpty()) return html;
        String out = html.replaceFirst(
            "<table id='av-heading-[^']+'[\\s\\S]*?</table>(?:<table width='100%' cellspacing='0' cellpadding='0' border='0'><tr><td height='\\d+'></td></tr></table>)?",
            "");
        return out;
    }

    /** Escaped raw source for an explicit toggle in the inline result card. */
    static String renderRaw(String output, boolean french, boolean dark) {
        Palette p = Palette.of(dark);
        String raw = output == null ? "" : output.strip();
        JsonElement element = parseResult(raw);
        if (element != null) raw = ArchvowGrammar.pretty(element);
        StringBuilder out = begin(p);
        heading(out, p, tr(french, "Raw output", "Sortie brute"), p.blue);
        out.append("<pre style='white-space:pre-wrap;font-family:monospace;color:").append(p.foreground).append("'>")
            .append(esc(cut(raw, 80000))).append("</pre>");
        return out.append("</body></html>").toString();
    }

    private static boolean isCheck(String command) {
        return "check".equals(command) || "full check".equals(command) || command.startsWith("check ");
    }

    private static void prompt(StringBuilder out, String prompt, Palette p, boolean fr) {
        heading(out, p, tr(fr, "AI handoff · task prompt", "Passage à l'IA · instructions de tâche"), p.blue);
        paragraph(out, tr(fr,
            "This is the actual Archvow prompt. Copy it to your AI assistant; no decision is made automatically.",
            "Ce sont les instructions réelles d'Archvow. Copie-les vers ton assistant IA ; aucune décision n'est prise automatiquement."), p.muted);
        // Swing's HTML renderer cannot consistently wrap PRE, so keep the exact line
        // breaks and escape the source while allowing the text to wrap naturally.
        out.append("<table width='100%' cellpadding='10'><tr><td bgcolor='").append(p.raised)
            .append("'><font color='").append(p.foreground).append("' face='monospaced'>");
        int count = 0;
        for (String line : prompt.split("\\R", -1)) {
            if (count++ > 0) out.append("<br>");
            out.append(esc(cut(line, 8000)).replace("  ", "&nbsp;&nbsp;"));
            if (count > 450) { out.append("<br>..."); break; }
        }
        out.append("</font></td></tr></table>");
    }

    private static void check(StringBuilder out, JsonObject report, Palette p, boolean fr, String label,
                              java.util.Set<String> knownComponents, String role) {
        int errors = intValue(report, "errors"), warnings = intValue(report, "warnings");
        boolean ok = bool(report, "ok");
        heading(out, p, ("full check".equals(label) ? tr(fr, "Full check", "Contrôle complet")
            : tr(fr, "Check & Gates", "Vérifications et validations")) + " · "
            + (ok ? tr(fr, "Passed", "Validé") : tr(fr, "Action required", "Action requise")), ok ? p.good : p.bad);
        summary(out, p, List.of(
            chip(errors + tr(fr, " errors", " erreurs"), errors > 0 ? p.bad : p.good),
            chip(warnings + tr(fr, " warnings", " avertissements"), warnings > 0 ? p.warn : p.good),
            chip(intArray(report, "components") + tr(fr, " components", " composants"), p.blue)));
        JsonArray violations = array(report, "violations");
        section(out, p, tr(fr, "Diagnostics", "Diagnostics") + " (" + violations.size() + ")");
        if (violations.size() == 0) empty(out, p, tr(fr, "No violations detected.", "Aucune violation détectée."));
        java.util.Set<String> known = new java.util.LinkedHashSet<>();
        if (knownComponents != null) known.addAll(knownComponents);
        if (known.isEmpty()) {
            for (JsonElement c : array(report, "components")) {
                if (c.isJsonObject()) {
                    String cid = str(c.getAsJsonObject(), "component");
                    if (!cid.isBlank()) known.add(cid);
                }
            }
        }
        String rulesMd = knownComponents != null ? ArchvowGuidance.rules(fr) : "";
        int count = 0;
        for (JsonElement item : violations) {
            if (!item.isJsonObject()) continue;
            JsonObject v = item.getAsJsonObject();
            String severity = str(v, "severity");
            String code = str(v, "code");
            String file = str(v, "file");
            String status = "error".equalsIgnoreCase(severity) ? tr(fr, "ERROR", "ERREUR") : tr(fr, "WARNING", "AVERTISSEMENT");
            String coded = (code.isBlank() ? status : code + " · " + status);
            // the rule in words first (archvow 2.1), then its code - as formatter.ts
            String rule = str(v, "title");
            String title = rule.isBlank() ? coded : rule;
            String content = rule.isBlank() ? str(v, "message") : coded + " — " + str(v, "message");
            StringBuilder details = new StringBuilder();
            if (!file.isBlank()) locationField(details, file, intValue(v, "line"), fr);
            if (knownComponents != null) {
                ArchvowGuidance.CheckSolution sol = ArchvowGuidance.solveCheck(
                    code, severity, str(v, "message"), str(v, "component"), file, intValue(v, "line"),
                    rulesMd, ArchvowGrammar.COMMANDS, known, fr);
                String whoColor = switch (sol.whoTone()) {
                    case "spec" -> p.good;
                    case "ctx" -> p.blue;
                    case "arch" -> p.warn;
                    default -> p.muted;
                };
                if (!sol.howToSolve().isBlank()) {
                    details.append("<table width='100%' cellspacing='0' cellpadding='6' border='0' style='margin-top:4px'><tr><td bgcolor='")
                        .append(p.bg).append("'><font color='").append(p.blue).append("'><b>")
                        .append(esc(tr(fr, "How to solve", "Comment résoudre"))).append(":</b></font> ")
                        .append("<font color='").append(p.foreground).append("'>").append(esc(sol.howToSolve())).append("</font>")
                        .append(" &nbsp;<font color='").append(whoColor).append("'><b>[").append(esc(sol.whoLabel())).append("]</b></font>")
                        .append("</td></tr></table>");
                }
                List<String> links = new ArrayList<>();
                boolean canPrepare = sol.prepare() != null && ArchvowRole.offered(role, sol.prepare().name());
                if ("component".equals(sol.primaryAction()) && !sol.component().isBlank()) {
                    links.add(compLink(sol, fr, true));
                } else if ("prepare".equals(sol.primaryAction()) && canPrepare) {
                    links.add(prepLink(sol.prepare(), fr, true));
                } else if ("prepare".equals(sol.primaryAction()) && !canPrepare && !sol.component().isBlank()) {
                    links.add(compLink(sol, fr, true));
                }
                if (!"prepare".equals(sol.primaryAction()) && canPrepare) {
                    links.add(prepLink(sol.prepare(), fr, false));
                }
                if (!"component".equals(sol.primaryAction()) && !("prepare".equals(sol.primaryAction()) && !canPrepare) && !sol.component().isBlank()) {
                    links.add(compLink(sol, fr, false));
                }
                if (sol.prepare() != null && !canPrepare) {
                    details.append("<div style='margin-top:4px;color:").append(p.muted).append("'>")
                        .append(esc(tr(fr, "Architect command: ", "Commande architecte : ")))
                        .append("<code>archvow ").append(esc(sol.prepare().name())).append("</code>")
                        .append(esc(tr(fr, " — ask an architect to run it.", " — demande à un architecte de la lancer.")))
                        .append("</div>");
                }
                if (sol.file() != null) {
                    links.add("<a href='" + CHECK_FILE + enc(sol.file().path()) + "|" + sol.file().line() + "'>"
                        + esc(sol.fileLabel()) + "</a>");
                }
                if (!code.isBlank()) {
                    links.add("<a href='" + CHECK_RULE + enc(code) + "'>" + esc(tr(fr, "View rule", "Voir la règle")) + "</a>");
                }
                if (!links.isEmpty()) {
                    details.append("<div style='margin-top:5px'>").append(String.join(" &nbsp;·&nbsp; ", links)).append("</div>");
                }
            }
            card(out, p, title, content, "error".equalsIgnoreCase(severity) ? p.bad : p.warn, details.toString());
            if (++count >= 35) break;
        }
        if (violations.size() > count) more(out, p, violations.size() - count, fr);
        JsonObject safety = obj(report, "safety");
        if (safety != null && safety.has("total")) {
            section(out, p, tr(fr, "Safety", "Sécurité"));
            paragraph(out, intValue(safety, "answered") + " / " + intValue(safety, "total")
                + tr(fr, " questions answered", " questions traitées"), p.foreground);
        }
        JsonObject budget = obj(report, "budget");
        if (budget != null) budget(out, budget, p, fr);
    }

    private static String compLink(ArchvowGuidance.CheckSolution sol, boolean fr, boolean primary) {
        String lbl = tr(fr, "Open ", "Ouvrir ") + sol.component()
            + (sol.viewLabel().isBlank() ? "" : " (" + sol.viewLabel() + ")") + " →";
        String inner = primary ? "<b>" + esc(lbl) + "</b>" : esc(lbl);
        return "<a href='" + CHECK_COMP + enc(sol.component()) + "|" + sol.view() + "'>" + inner + "</a>";
    }

    private static String prepLink(ArchvowGuidance.GuideCommand cmd, boolean fr, boolean primary) {
        JsonObject vals = new JsonObject();
        for (var e : cmd.values().entrySet()) vals.addProperty(e.getKey(), e.getValue());
        String lbl = tr(fr, "Prepare: ", "Préparer : ") + cmd.name();
        String inner = primary ? "<b>" + esc(lbl) + "</b>" : esc(lbl);
        return "<a href='" + CHECK_FIX + enc(cmd.name()) + "|" + enc(vals.toString()) + "'>" + inner + "</a>";
    }

    private static void audit(StringBuilder out, JsonArray entries, Palette p, boolean fr) {
        int flagged = 0;
        for (JsonElement item : entries) if (item.isJsonObject() && array(item.getAsJsonObject(), "flags").size() > 0) flagged++;
        heading(out, p, tr(fr, "Audit · Human decisions & traceability", "Audit · Décisions humaines et traçabilité"),
            flagged == 0 ? p.good : p.warn);
        summary(out, p, List.of(
            chip(entries.size() + tr(fr, " records", " enregistrements"), p.blue),
            chip(flagged + tr(fr, " to review", " à vérifier"), flagged > 0 ? p.warn : p.good)));
        if (entries.size() == 0) {
            empty(out, p, tr(fr, "No recorded decisions, assumptions, hazards or invariants yet.",
                "Aucune décision, hypothèse, hazard ou invariant enregistré."));
            return;
        }
        if (flagged > 0) section(out, p, tr(fr, "Records to review", "Enregistrements à vérifier"));
        // Flagged first: a user should not need to scan many approved decisions to find an anomaly.
        int rendered = 0;
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1 && flagged > 0 && flagged < entries.size())
                section(out, p, tr(fr, "Other records", "Autres enregistrements"));
            for (JsonElement el : entries) {
                if (!el.isJsonObject()) continue;
                JsonObject row = el.getAsJsonObject();
                boolean needsReview = array(row, "flags").size() > 0;
                if (needsReview != (pass == 0)) continue;
                String reference = str(row, "ref");
                String kind = str(row, "kind");
                String[] questionAnswer = str(row, "text").split("\\s+->\\s+", 2);
                StringBuilder extra = new StringBuilder();
                if (questionAnswer.length == 2) field(extra, p, tr(fr, "Recorded answer", "Réponse enregistrée"), questionAnswer[1]);
                String author = str(row, "by");
                String date = str(row, "on");
                String meta = (author.isBlank() ? tr(fr, "Unknown author", "Auteur inconnu") : author)
                    + (date.length() >= 10 ? " · " + date.substring(0, 10) : "");
                field(extra, p, tr(fr, "Recorded by", "Enregistré par"), meta);
                JsonObject commit = obj(row, "commit");
                if (commit != null) field(extra, p, "Git", str(commit, "commit") + " · " + str(commit, "subject"));
                else field(extra, p, "Git", tr(fr, "Not committed", "Non commité"));
                for (JsonElement f : array(row, "flags"))
                    field(extra, p, tr(fr, "Review", "À vérifier"), asText(f));
                card(out, p, kind + " · " + reference, questionAnswer[0], needsReview ? p.warn : p.good, extra.toString());
                if (++rendered == 50) { more(out, p, entries.size() - rendered, fr); return; }
            }
        }
    }

    private static void doctor(StringBuilder out, JsonArray findings, Palette p, boolean fr) {
        int fails = 0, warns = 0;
        for (JsonElement item : findings) {
            if (!item.isJsonObject()) continue;
            String status = str(item.getAsJsonObject(), "status");
            if ("fail".equalsIgnoreCase(status)) fails++;
            else if ("warn".equalsIgnoreCase(status)) warns++;
        }
        heading(out, p, tr(fr, "Doctor · Environment diagnostics", "Doctor · Diagnostic de l'environnement"),
            fails > 0 ? p.bad : warns > 0 ? p.warn : p.good);
        summary(out, p, List.of(
            chip(fails + tr(fr, " failures", " échecs"), fails > 0 ? p.bad : p.good),
            chip(warns + tr(fr, " warnings", " avertissements"), warns > 0 ? p.warn : p.good),
            chip((findings.size() - fails - warns) + " OK", p.good)));
        if (findings.size() == 0) {
            empty(out, p, tr(fr, "No environment checks returned.", "Aucun contrôle d'environnement renvoyé."));
            return;
        }
        int rendered = 0;
        for (String level : List.of("fail", "warn", "ok")) {
            int n = 0;
            for (JsonElement item : findings) if (item.isJsonObject() && level.equalsIgnoreCase(str(item.getAsJsonObject(), "status"))) n++;
            if (n == 0) continue;
            section(out, p, switch (level) {
                case "fail" -> tr(fr, "To fix", "À corriger");
                case "warn" -> tr(fr, "Warnings", "Avertissements");
                default -> tr(fr, "Working correctly", "Fonctionne correctement");
            });
            for (JsonElement el : findings) {
                if (!el.isJsonObject()) continue;
                JsonObject finding = el.getAsJsonObject();
                if (!level.equalsIgnoreCase(str(finding, "status"))) continue;
                String fix = str(finding, "fix");
                StringBuilder extra = new StringBuilder();
                if (!fix.isBlank()) field(extra, p, tr(fr, "Suggested fix", "Correction proposée"), fix);
                card(out, p, str(finding, "check") + " · " + level.toUpperCase(Locale.ROOT),
                    str(finding, "detail"), "fail".equals(level) ? p.bad : "warn".equals(level) ? p.warn : p.good,
                    extra.toString());
                if (++rendered == 50) { more(out, p, findings.size() - rendered, fr); return; }
            }
        }
    }

    /** The links of a try result (0.25.1, 1.2.0): open the copy's spec, open its folder, copy its path. */
    static final String TRY_SPEC = "archvow-try-spec:";
    static final String TRY_OPEN = "archvow-try-open:";
    static final String TRY_COPY = "archvow-try-copy:";

    /** The folder a {@link #TRY_SPEC} link names, or "". */
    static String tryFolder(String link) { return tryLink(link, TRY_SPEC); }

    /** The folder a try link of this {@code kind} (TRY_SPEC, TRY_OPEN, TRY_COPY) names, or "". */
    static String tryLink(String link, String kind) {
        if (link == null || !link.startsWith(kind)) return "";
        return java.net.URLDecoder.decode(link.substring(kind.length()), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String tryChange(JsonObject c, boolean fr) {
        String kind = str(c, "kind");
        return "new_module".equals(kind) ? tr(fr, "new module", "nouveau module")
            : "import_added".equals(kind) ? tr(fr, "one import added", "un import ajouté") : str(c, "change");
    }

    /**
     * archvow try --json (2.1): the example copied, the change an AI often makes, what check says - as formatter.ts.
     * 1.2.0: every word in the page's language (try --language gives the findings' names and what to do), the folder
     * once at the top with Open / Copy path / Read the spec, the change in a monospace font.
     */
    private static void tryResult(StringBuilder out, JsonObject r, Palette p, boolean fr) {
        int errors = intValue(r, "errors");
        JsonObject before = obj(r, "before");
        String folder = str(r, "folder");
        String[] parts = folder.split("[\\\\/]");
        List<String> kept = new java.util.ArrayList<>();
        for (String part : parts) if (!part.isBlank()) kept.add(part);
        String shortFolder = kept.size() > 2 ? "…/" + kept.get(kept.size() - 2) + "/" + kept.get(kept.size() - 1) : folder;
        String encoded = java.net.URLEncoder.encode(folder, java.nio.charset.StandardCharsets.UTF_8);
        heading(out, p, errors > 0 ? tr(fr, "archvow caught both changes, before any review", "archvow a attrapé les deux changements, avant toute relecture")
            : "archvow try", errors > 0 ? p.good : p.warn);
        paragraph(out, tr(fr, "On a copy of the finished example, in a scratch folder. Your repository was not touched.",
            "Sur une copie de l'exemple fini, dans un dossier jetable. Ton dépôt n'a pas été touché."), p.muted);
        out.append("<p><font color='").append(p.muted).append("'>").append(esc(tr(fr, "Folder", "Dossier"))).append("</font>&nbsp;&nbsp;")
            .append("<code>").append(esc(shortFolder)).append("</code>&nbsp;&nbsp; ")
            .append("<a href='").append(TRY_OPEN).append(encoded).append("'>").append(esc(tr(fr, "Open", "Ouvrir"))).append("</a>&nbsp;&nbsp; ")
            .append("<a href='").append(TRY_COPY).append(encoded).append("'>").append(esc(tr(fr, "Copy path", "Copier le chemin"))).append("</a>&nbsp;&nbsp; ")
            .append("<a href='").append(TRY_SPEC).append(encoded).append("'>").append(esc(tr(fr, "Read the example's spec", "Lire la spec de l'exemple"))).append("</a></p>");
        JsonArray changes = array(r, "changes");
        List<String> what = new java.util.ArrayList<>();
        for (JsonElement c : changes) if (c.isJsonObject()) what.add(tryChange(c.getAsJsonObject(), fr));
        int was = intValue(before, "errors") + intValue(before, "warnings");
        String[][] steps = {
            {tr(fr, "Copied the example", "Copié l'exemple"), str(r, "example") + " · " + (was == 0 ? tr(fr, "all checks green", "tous les contrôles au vert")
                : intValue(before, "errors") + tr(fr, " errors before", " erreurs avant"))},
            {tr(fr, "Made a change an AI often makes", "Fait un changement que fait souvent une IA"), String.join(", ", what)},
            {tr(fr, "Ran Check: " + errors + " error" + (errors == 1 ? "" : "s"), "Lancé Check : " + errors + " erreur" + (errors == 1 ? "" : "s")),
                tr(fr, "the commit and the CI would stop here", "le commit et la CI s'arrêteraient ici")}};
        out.append("<table cellspacing='0' cellpadding='3' border='0'>");
        for (int i = 0; i < steps.length; i++) {
            out.append("<tr><td valign='top'><b>").append(i + 1).append(".</b></td><td><b>").append(esc(steps[i][0])).append("</b> <font color='")
                .append(p.muted).append("'>· ").append(esc(steps[i][1])).append("</font></td></tr>");
        }
        out.append("</table>").append(spacer(6));
        section(out, p, tr(fr, "The change", "Le changement"));
        String shortcut = tr(fr, "# a shortcut to the code of another layer", "# un raccourci vers une autre couche");
        out.append("<table width='100%' cellspacing='0' cellpadding='10' border='0' bgcolor='").append(p.raised).append("'><tr><td>");
        for (JsonElement c : changes) {
            if (!c.isJsonObject()) continue;
            JsonObject change = c.getAsJsonObject();
            out.append("<div style='font-family:monospace;'><font face='JetBrains Mono, Menlo, Consolas, monospace' color='").append(p.foreground).append("'>")
                .append(esc(str(change, "file"))).append("</font> <font color='").append(p.muted).append("'>(").append(esc(tryChange(change, fr))).append(")</font></div>");
            for (JsonElement line : array(change, "lines"))
                out.append("<div style='font-family:monospace;'><font face='JetBrains Mono, Menlo, Consolas, monospace' color='").append(p.good).append("'>+ ")
                    .append(esc(asText(line).replace("# a shortcut to the code of another layer", shortcut))).append("</font></div>");
        }
        out.append("</td></tr></table>").append(spacer(8));
        paragraph(out, tr(fr, "Both look harmless. Neither is in the spec: one module nobody decided on, and a shortcut across layers.",
            "Les deux ont l'air inoffensifs. Aucun n'est dans la spec : un module que personne n'a décidé, et un raccourci entre couches."), p.foreground);
        section(out, p, tr(fr, "What caught it", "Ce qui l'a attrapé"));
        for (JsonElement el : array(r, "violations")) {
            if (!el.isJsonObject()) continue;
            JsonObject v = el.getAsJsonObject();
            String file = str(v, "file").replace('\\', '/');
            String name = file.substring(file.lastIndexOf('/') + 1);
            int line = intValue(v, "line");
            String where = str(v, "code") + (name.isBlank() ? "" : " · " + name + (line > 0 ? ":" + line : ""));
            JsonObject guide = obj(v, "guide");
            String title = !str(guide, "title").isBlank() ? str(guide, "title") : !str(v, "title").isBlank() ? str(v, "title") : str(v, "code");
            String fix = str(guide, "fix");
            String extra = fix.isBlank() ? "" : "<table cellspacing='0' cellpadding='0' border='0'><tr><td valign='top' nowrap><font color='" + p.muted + "'>"
                + esc(tr(fr, "What to do:", "Que faire :")) + "</font>&nbsp;&nbsp;</td><td>" + esc(fix).replaceAll("`([^`]+)`", "<code>$1</code>") + "</td></tr></table>";
            card(out, p, title, where, "error".equalsIgnoreCase(str(v, "severity")) ? p.bad : p.warn, extra);
        }
    }

    private static void next(StringBuilder out, JsonElement json, Palette p, boolean fr) {
        JsonArray components = json.isJsonArray() ? json.getAsJsonArray() : array(json.getAsJsonObject(), "components");
        JsonObject budget = json.isJsonObject() ? obj(json.getAsJsonObject(), "budget") : null;
        int ready = 0, blocked = 0;
        for (JsonElement el : components) {
            if (!el.isJsonObject()) continue;
            String readiness = str(el.getAsJsonObject(), "readiness").toLowerCase(Locale.ROOT);
            if (readiness.startsWith("ready")) ready++;
            if (readiness.startsWith("blocked")) blocked++;
        }
        heading(out, p, tr(fr, "Next · What to work on", "Next · Prochaines actions"), blocked > 0 ? p.warn : p.blue);
        summary(out, p, List.of(
            chip(components.size() + tr(fr, " components", " composants"), p.blue),
            chip(ready + tr(fr, " ready", " prêts"), p.good),
            chip(blocked + tr(fr, " blocked", " bloqués"), blocked > 0 ? p.warn : p.good)));
        if (components.size() == 0) empty(out, p,
            tr(fr, "Nothing planned. Add a component using 'component add'.",
                "Aucun composant planifié. Utilise « component add » pour en ajouter un."));
        int rendered = 0;
        for (JsonElement el : components) {
            if (!el.isJsonObject()) continue;
            JsonObject component = el.getAsJsonObject();
            String readiness = str(component, "readiness");
            String level = readiness.toLowerCase(Locale.ROOT);
            String color = level.startsWith("ready") ? p.good : level.startsWith("blocked") ? p.warn : p.blue;
            StringBuilder extra = new StringBuilder();
            if (component.has("started")) field(extra, p, tr(fr, "Started", "Démarré"), str(component, "started"));
            for (JsonElement note : array(component, "notes")) field(extra, p,
                tr(fr, "Attention", "Attention"), asText(note));
            if (component.has("tokens")) field(extra, p, tr(fr, "Spec size", "Taille de la spec"), str(component, "tokens") + " tokens");
            if (component.has("suggested")) field(extra, p, tr(fr, "Suggested answers", "Réponses suggérées"),
                ArchvowOverview.suggested(intValue(component, "suggested"), readiness, fr));
            if (level.startsWith("blocked")) field(extra, p, tr(fr, "Suggested command", "Commande suggérée"),
                "archvow specify " + str(component, "component"));
            card(out, p, str(component, "component") + " · " + readiness,
                str(component, "type"), color, extra.toString());
            if (++rendered >= 45) break;
        }
        if (components.size() > rendered) more(out, p, components.size() - rendered, fr);
        if (budget != null) budget(out, budget, p, fr);
    }

    private static void budget(StringBuilder out, JsonObject budget, Palette p, boolean fr) {
        section(out, p, tr(fr, "Change budget", "Budget de changement"));
        String base = str(budget, "base");
        if (!base.isBlank()) field(out, p, tr(fr, "Compared with", "Comparé à"), base);
        if (budget.has("files")) field(out, p, tr(fr, "Files", "Fichiers"),
            str(budget, "files") + " / " + str(budget, "max_files"));
        if (budget.has("added_lines")) field(out, p, tr(fr, "Lines added", "Lignes ajoutées"),
            str(budget, "added_lines") + " / " + str(budget, "max_added_lines"));
        if (bool(budget, "full")) paragraph(out,
            tr(fr, "Change budget reached: commit/review before continuing.",
                "Budget atteint : valider et revoir les modifications avant de continuer."), p.warn);
    }

    private static void catalog(StringBuilder out, JsonObject catalog, Palette p, boolean fr) {
        JsonArray templates = array(catalog, "templates");
        heading(out, p, tr(fr, "Template catalog", "Catalogue de modèles"), p.blue);
        summary(out, p, List.of(chip(templates.size() + tr(fr, " templates", " modèles"), p.blue)));
        if (templates.size() == 0) {
            empty(out, p, tr(fr, "No templates found. A company's template is given by its folder: archvow init <package> -t <folder>.",
                "Aucun modèle trouvé. Le template d'une entreprise se donne par son dossier : archvow init <package> -t <dossier>."));
            return;
        }
        int shown = 0;
        for (JsonElement el : templates) {
            if (!el.isJsonObject()) continue;
            JsonObject template = el.getAsJsonObject();
            String name = str(template, "name");
            StringBuilder details = new StringBuilder();
            field(details, p, tr(fr, "Version", "Version"), str(template,"version"));
            field(details, p, tr(fr, "Language · Type", "Langue · Type"),
                str(template,"language") + " · " + str(template,"kind"));
            field(details, p, tr(fr, "Architecture", "Architecture"), str(template,"style"));
            JsonObject kinds = obj(template,"component_types");
            if (kinds != null) field(details, p, tr(fr,"Component types", "Types de composants"),
                String.join(", ", kinds.keySet()));
            JsonArray questions = array(template,"questions");
            field(details, p, tr(fr,"Initialization questions", "Questions d'initialisation"),
                Integer.toString(questions.size()));
            card(out, p, name, str(template,"description"), p.blue, details.toString());
            if (++shown >= 25) { more(out, p, templates.size() - shown, fr); break; }
        }
        paragraph(out, tr(fr, "To answer a template's questions, open Commands → init.",
            "Pour répondre aux questions d'un modèle, ouvre Commandes → init."), p.muted);
    }

    /** What archvow init printed (0.25.1), as formatter.ts's initReport: the banner's words without its drawing,
     *  the ✔ lines, the ! lines with the indented lines under them, Next, and any other line. */
    record InitReport(String version, List<String> done, List<List<String>> attention, List<String> next, List<String> other) {}

    static InitReport initReport(String output) {
        String version = "";
        List<String> done = new java.util.ArrayList<>();
        List<List<String>> attention = new java.util.ArrayList<>();
        List<String> next = new java.util.ArrayList<>();
        List<String> other = new java.util.ArrayList<>();
        for (String line : output.split("\\R")) {
            String words = line.replaceAll("[\\u2580-\\u259F]", "").trim();
            if (words.isEmpty()) continue;
            if (!words.equals(line.trim()) && version.isEmpty()) { version = words; continue; }  // the banner's line
            if (words.startsWith("✔")) done.add(words.replaceFirst("^✔\\s*", ""));
            else if (words.startsWith("!")) attention.add(new java.util.ArrayList<>(List.of(words.replaceFirst("^!\\s*", ""))));
            else if (words.startsWith("Next:")) {
                next.clear();
                for (String part : words.replaceFirst("^Next:\\s*", "").split("\\s{2,}")) if (!part.isBlank()) next.add(part);
            } else if (Character.isWhitespace(line.charAt(0)) && !attention.isEmpty()) attention.get(attention.size() - 1).add(words);
            else other.add(words);
        }
        return new InitReport(version, done, attention, next, other);
    }

    private static void init(StringBuilder out, String output, Palette p, boolean fr) {
        heading(out, p, tr(fr, "Project initialized", "Projet initialisé"), p.good);
        if (output.isBlank()) {
            empty(out, p, tr(fr, "No output returned.", "Aucune sortie renvoyée."));
            return;
        }
        InitReport r = initReport(output);
        if (!r.version().isEmpty()) paragraph(out, r.version(), p.muted);
        if (!r.done().isEmpty()) {
            section(out, p, tr(fr, "Done", "Fait"));
            for (String d : r.done()) out.append("<div style='margin:0 0 6px 0'><span style='color:").append(p.good)
                .append("'>✔</span> ").append(esc(d)).append("</div>");
        }
        if (!r.attention().isEmpty()) {
            section(out, p, tr(fr, "Needs attention", "À regarder"));
            for (List<String> a : r.attention()) {
                String text = a.get(0);
                String[] parts = text.split(":\\s+", 2);
                StringBuilder details = new StringBuilder();
                if (a.size() > 1) {
                    details.append("<pre style='white-space:pre-wrap;color:").append(p.muted).append("'>");
                    for (String d : a.subList(1, a.size())) details.append(esc(d)).append("\n");
                    details.append("</pre>");
                }
                card(out, p, parts.length > 1 ? parts[0] : text, parts.length > 1 ? parts[1] : "", p.warn, details.toString());
            }
        }
        for (String line : r.other()) paragraph(out, line, p.foreground);
        if (!r.next().isEmpty()) {
            section(out, p, tr(fr, "Next", "Ensuite"));
            StringBuilder fields = new StringBuilder();
            for (String n : r.next()) {
                java.util.regex.Matcher command = java.util.regex.Pattern.compile("archvow [a-z-]+").matcher(n);
                boolean found = command.find();
                String label = found ? n.replace(command.group(), "").replaceFirst(":\\s*$", "").trim() : "";
                field(fields, p, label.isEmpty() ? tr(fr, "Now", "Maintenant") : label, found ? command.group() : n);
            }
            out.append(fields);
        }
    }

    /** No heading of its own: the card around it already says "Command result" (it said it twice, 0.12.1). */
    private static void generic(StringBuilder out, JsonElement value, Palette p, boolean fr) {
        if (value.isJsonObject()) {
            JsonObject root = value.getAsJsonObject();
            // 0037: omit noisy generic "Details" title; the card header already names the command.
            fieldsCard(out, p, root, "", fr);
        } else if (value.isJsonArray()) {
            JsonArray rows = value.getAsJsonArray();
            summary(out, p, List.of(chip(rows.size() + tr(fr," items", " éléments"), p.blue)));
            int index = 0;
            for (JsonElement el : rows) {
                if (++index > 45) { more(out, p, rows.size() - 45, fr); break; }
                if (el.isJsonObject()) fieldsCard(out, p, el.getAsJsonObject(),
                    tr(fr,"Item", "Élément") + " " + index, fr);
                else card(out, p, Integer.toString(index), asText(el), p.blue, "");
            }
        } else paragraph(out, asText(value), p.foreground);
    }

    private static void fieldsCard(StringBuilder out, Palette p, JsonObject object, String title, boolean fr) {
        fieldsCard(out, p, object, title, fr, 0);
    }

    private static void fieldsCard(StringBuilder out, Palette p, JsonObject object, String title,
                                   boolean fr, int depth) {
        if (depth > 3) {
            paragraph(out, tr(fr, "Additional details in Raw output", "Informations supplémentaires dans Sortie brute"), p.muted);
            return;
        }
        StringBuilder extra = new StringBuilder();
        List<String> shortInline = new ArrayList<>();
        StringBuilder longRows = new StringBuilder();
        List<java.util.Map.Entry<String, JsonElement>> nested = new ArrayList<>();
        int count = 0;
        for (var entry : object.entrySet()) {
            if (++count > 45) { field(longRows, p, "…", tr(fr,"More in Raw output", "Suite dans Sortie brute")); break; }
            JsonElement item = entry.getValue();
            if (item.isJsonArray() || item.isJsonObject()) nested.add(entry);
            else {
                String text = cut(asText(item), 600);
                if (text.isBlank()) continue;
                if (text.length() <= 38 && !text.contains("\n")) {
                    shortInline.add("<font color='" + p.muted + "'><b>" + esc(entry.getKey()) + ":</b></font> " + esc(text));
                } else {
                    field(longRows, p, entry.getKey(), text);
                }
            }
        }
        if (!shortInline.isEmpty()) {
            extra.append("<div style='margin-top:0;'>").append(String.join(" &nbsp;&nbsp; ", shortInline)).append("</div>");
        }
        extra.append(longRows);
        card(out, p, title, "", p.blue, extra.toString());
        for (var entry : nested) {
            JsonElement child = entry.getValue();
            String name = entry.getKey();
            if (child.isJsonObject()) {
                section(out, p, name);
                fieldsCard(out, p, child.getAsJsonObject(), name, fr, depth + 1);
            } else {
                JsonArray values = child.getAsJsonArray();
                section(out, p, name + " (" + values.size() + ")");
                if (values.size() == 0) { empty(out, p, tr(fr,"No entries", "Aucune entrée")); continue; }
                int index = 0;
                for (JsonElement v : values) {
                    if (++index > 22) { more(out, p, values.size() - 22, fr); break; }
                    if (v.isJsonObject()) {
                        JsonObject row = v.getAsJsonObject();
                        String heading = str(row,"name");
                        if (heading.isBlank()) heading = str(row,"id");
                        if (heading.isBlank()) heading = str(row,"code");
                        if (heading.isBlank()) heading = name + " " + index;
                        fieldsCard(out, p, row, heading, fr, depth + 1);
                    } else card(out, p, name + " " + index, cut(asText(v), 600), p.blue, "");
                }
            }
        }
    }

    private static JsonElement parseResult(String raw) {
        if (raw.isBlank()) return null;
        try { return JsonParser.parseString(raw); }
        catch (RuntimeException ignored) {
            int start = raw.indexOf('['), end = raw.lastIndexOf(']');
            if (start >= 0 && end > start) {
                try { return JsonParser.parseString(raw.substring(start, end + 1)); }
                catch (RuntimeException ignoredAgain) { /* prefixes are not necessarily JSON */ }
            }
            JsonObject obj = ArchvowGrammar.parseObject(raw);
            return obj;
        }
    }

    private static StringBuilder begin(Palette p) {
        // sizes from the IDE's font, in pt (ArchvowHtml): "12px" and h3/h4 drew text far larger than the IDE's
        return new StringBuilder(ArchvowHtml.body(p.foreground, null));
    }
    /** Native Swing paints the rounded surface behind these transparent HTML tables (0036: compact spacing). */
    private static void heading(StringBuilder out, Palette p, String title, String accent) {
        out.append("<table id='av-heading-").append(accentName(p, accent))
            .append("' width='100%' cellspacing='0' cellpadding='0' border='0'><tr>")
            .append("<td width='5'>&nbsp;</td>")
            .append("<td width='22' align='center'><font color='")
            .append(accent).append("'><b>&#9670;</b></font></td>")
            .append("<td style='padding:4px 6px;'>")
            .append("<div>")  // 1.2.0: no "ARCHVOW · RESULT" over it - the tab already says Result
            .append(ArchvowHtml.heading(esc(title), 1.0, "color:" + accent + "; margin:1px 0;"))
            .append("</div></td></tr></table>")
            .append(spacer(6));
    }
    private static void section(StringBuilder out, Palette p, String label) {
        out.append("<div style='margin-top:6px;'>")
            .append(ArchvowHtml.heading(esc(label), 1.0, "color:" + p.foreground + "; margin:2px 0 4px 0;"))
            .append("</div>");
    }
    private static void summary(StringBuilder out, Palette p, List<String> chips) {
        out.append("<table cellspacing='5' cellpadding='0' style='margin:3px 0 6px;'><tr>");
        for (String item : chips) {
            out.append("<td id='av-chip' style='padding:4px 8px;'>")
                .append(item).append("</td>");
        }
        out.append("</tr></table>");
    }
    private static String chip(String text, String color) {
        return "<b><font color='" + color + "'>&#9679;&nbsp;" + esc(text) + "</font></b>";
    }
    private static void card(StringBuilder out, Palette p, String title, String body, String accent, String extraHtml) {
        boolean hasTitle = title != null && !title.isBlank();
        out.append("<table id='av-card-").append(accentName(p, accent))
            .append("' width='100%' cellspacing='0' cellpadding='0' border='0'>")
            .append("<tr><td width='5'>&nbsp;</td>")
            .append("<td><table width='100%' cellspacing='0' cellpadding='6' border='0'><tr><td>");
        if (hasTitle) {
            out.append("<font color='").append(accent).append("'><b>&#9679;</b></font>&nbsp;")
                .append("<b><font color='").append(p.foreground).append("'>")
                .append(esc(title)).append("</font></b>");
        }
        if (body != null && !body.isBlank()) out.append("<div style='margin-top:").append(hasTitle ? "3px" : "0").append(";'>")
            .append(esc(cut(body, 4500))).append("</div>");
        if (extraHtml != null && !extraHtml.isEmpty()) out.append("<div style='margin-top:").append(hasTitle || (body != null && !body.isBlank()) ? "3px" : "0").append(";'>")
            .append(extraHtml).append("</div>");
        out.append("</td></tr></table></td></tr></table>")
            .append(spacer(6));
    }
    /** Fixed HTML table height is respected by Swing's renderer; CSS margins are not. */
    private static String spacer(int height) {
        return "<table width='100%' cellspacing='0' cellpadding='0' border='0'>"
            + "<tr><td height='" + height + "'></td></tr></table>";
    }
    private static String accentName(Palette p, String color) {
        if (p.good.equals(color)) return "good";
        if (p.warn.equals(color)) return "warn";
        if (p.bad.equals(color)) return "bad";
        return "blue";
    }
    private static void field(StringBuilder out, Palette p, String key, String value) {
        if (value == null || value.isBlank()) return;
        out.append("<div style='margin-top:4px;'><font color='").append(p.muted).append("'><b>")
            .append(esc(key)).append(":</b></font> ").append(esc(cut(value, 2500))).append("</div>");
    }

    private static void locationField(StringBuilder out, String path, int line, boolean fr) {
        if (path == null || path.isBlank()) return;
        String normalized = path.replace('\\', '/');
        // ComponentView paints ArchvowFilePlanView itself: pixel-identical to the form's Files tree.
        out.append("<div style='margin-top:6px;'><img src='")
            .append(ArchvowHtmlFileIcons.imageSource(normalized, line, fr))
            .append("'></div>");
    }
    private static void paragraph(StringBuilder out, String text, String color) {
        out.append("<p style='color:").append(color).append(";'>").append(esc(text)).append("</p>");
    }
    private static void empty(StringBuilder out, Palette p, String text) { paragraph(out, text, p.muted); }
    private static void more(StringBuilder out, Palette p, int count, boolean fr) {
        if (count > 0) paragraph(out, "+" + count + tr(fr, " more entries (see Raw output)", " autres éléments (voir Sortie brute)"), p.muted);
    }
    private static JsonArray array(JsonObject o, String key) {
        JsonElement el = o == null ? null : o.get(key);
        return el != null && el.isJsonArray() ? el.getAsJsonArray() : new JsonArray();
    }
    private static JsonObject obj(JsonObject o, String key) {
        JsonElement el = o == null ? null : o.get(key);
        return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
    }
    private static int intArray(JsonObject o, String key) { return array(o, key).size(); }
    private static int intValue(JsonObject obj, String name) {
        try { return obj.get(name).getAsInt(); }
        catch (RuntimeException ex) { return 0; }
    }
    private static boolean bool(JsonObject obj, String name) {
        try { return obj.get(name).getAsBoolean(); }
        catch (RuntimeException ex) { return false; }
    }
    private static String str(JsonObject obj, String name) {
        JsonElement value = obj == null ? null : obj.get(name);
        if (value == null || value.isJsonNull()) return "";
        return asText(value);
    }
    private static String asText(JsonElement value) {
        if (value == null || value.isJsonNull()) return "";
        String text = value.isJsonPrimitive() ? value.getAsString() : value.toString();
        return cut(text, 4500);
    }
    private static String cut(String text, int max) { return text.length() > max ? text.substring(0, max) + "…" : text; }
    private static String tr(boolean french, String en, String fr) { return french ? fr : en; }
    static String advice(String output, boolean french) {
        String lower = output.toLowerCase(Locale.ROOT);
        if (lower.contains("no module named archvow"))
            return french ? "Archvow n'est pas installé dans ce Python. Installe-le dans cet environnement."
                          : "Archvow is not installed in this Python environment.";
        if (lower.contains("cannot run program") || lower.contains("no such file or directory"))
            return french ? "L'exécutable est introuvable. Vérifie le chemin Python dans les paramètres Archvow."
                          : "Executable not found. Check the Python path in Archvow settings.";
        if (lower.contains("permission denied") || lower.contains("access denied"))
            return french ? "Accès refusé : vérifie les permissions du dossier ou de l'exécutable."
                          : "Access denied: check directory and executable permissions.";
        return "";
    }
    private static String esc(String input) {
        return input == null ? "" : input.replace("&", "&amp;").replace("<", "&lt;")
            .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
