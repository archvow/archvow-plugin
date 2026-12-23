package org.archvow.idea;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** The component's progress bar (0.12.0) on the contract's recorded show JSON; the same as VS Code's progress(). */
public final class ProgressRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static String said(List<ArchvowProgress.Part> parts) {
        StringBuilder out = new StringBuilder();
        for (ArchvowProgress.Part p : parts) out.append(p.key()).append(' ').append(p.done()).append('/').append(p.total()).append(p.complete() ? "+" : "-").append(';');
        return out.toString();
    }

    public static void main(String[] args) throws Exception {
        Path contract = Path.of(System.getProperty("archvow.contract", "../contract/cli"));
        Path file = contract.resolve("pyspark-pipeline/show/clean_orders.json");
        if (Files.isRegularFile(file)) {
            JsonObject view = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            List<ArchvowProgress.Part> parts = ArchvowProgress.parts(view, false);
            // archvow 1.21: the shipped project's two business examples (no test yet) count, as on the VS Code page
            check(said(parts).equals("decisions 9/9+;safety 5/5+;tasks 0/3-;examples 0/2-;"), "clean_orders: " + said(parts));
            check(ArchvowProgress.tooltip(parts).equals("Decisions made: 9/9 · Safety answered: 5/5 · Tasks done: 0/3 · Examples passing: 0/2"), "tooltip");
            check(ArchvowProgress.tooltip(ArchvowProgress.parts(view, true)).startsWith("Décisions prises: 9/9 · Sûreté traitée: 5/5"), "tooltip FR");
            String html = ArchvowProgress.html(view, false, false);
            check(html.contains("data-part='decisions'") && html.contains("width='100%' height='6' bgcolor='#388A34'"), "decisions complete green");
            // archvow 2.0.1: every safety question of the example answered - green too, as decisions
            check(html.split("width='100%' height='6' bgcolor='#388A34'", -1).length - 1 >= 2, "safety 5/5 complete green");
        } else {
            System.out.println("(contract not found from " + Path.of("").toAbsolutePath() + ": recorded component not read)");
        }
        JsonObject made = JsonParser.parseString("{\"decisions\":[{\"answer\":null},{\"answer\":\"yes\"}],\"safety\":[],"
            + "\"examples\":[{\"name\":\"a\",\"tested\":true,\"unchanged\":true,\"result\":\"passing\"},"
            + "{\"name\":\"b\",\"tested\":true,\"unchanged\":false,\"result\":\"passing\"},"
            + "{\"name\":\"d\",\"tested\":true,\"unchanged\":true,\"result\":\"failing\"},"
            + "{\"name\":\"c\",\"tested\":false}]}").getAsJsonObject();
        // archvow 1.21: an example counts once its test passes (the test's verdict, result), files unchanged
        check(said(ArchvowProgress.parts(made, false)).equals("decisions 1/2-;examples 1/4-;"), "examples counted, empty parts left out");
        check(new ArchvowProgress.Part("tasks", "Tasks done", 19, 20).fill() == 90, "nearly done shown full");
        check(new ArchvowProgress.Part("tasks", "Tasks done", 1, 50).fill() == 10, "started shown empty");
        check(ArchvowProgress.html(new JsonObject(), false, false).isEmpty(), "a bar with nothing to count");
        // 1.7.5 + 0025: questioned decisions/safety and component drift keep 3/3 full width in amber (never green)
        JsonObject questioned = JsonParser.parseString("{"
            + "\"decisions\":[{\"answer\":\"not specified\",\"questioned\":{\"why\":\"missing\"}},"
            + "{\"answer\":\"not specified\",\"questioned\":{\"why\":\"missing\"}},"
            + "{\"answer\":\"not specified\",\"questioned\":{\"why\":\"missing\"}}],"
            + "\"safety\":[{\"status\":\"answered\",\"state\":\"questioned\"}],"
            + "\"drift\":[{\"code\":\"ARCH064\",\"place\":\"decisions\",\"text\":\"q\"}]}").getAsJsonObject();
        List<ArchvowProgress.Part> qp = ArchvowProgress.parts(questioned, false);
        check(said(qp).equals("decisions 3/3-;safety 1/1-;"), "questioned 3/3 and 1/1 are not green-complete: " + said(qp));
        check(qp.get(0).fill() == 100 && qp.get(1).fill() == 100, "questioned bars stay full width (3/3, 1/1)");
        check(ArchvowProgress.tooltip(qp).equals("Decisions made: 3/3 · 3 questioned · Safety answered: 1/1 · 1 questioned"),
            "questioned tooltip: " + ArchvowProgress.tooltip(qp));
        check(ArchvowProgress.tooltip(ArchvowProgress.parts(questioned, true))
            .equals("Décisions prises: 3/3 · 3 mises en question · Sûreté traitée: 1/1 · 1 mise en question"), "questioned tooltip FR");
        String qHtml = ArchvowProgress.html(questioned, false, false);
        check(!qHtml.contains("#388A34") && qHtml.contains("bgcolor='#D18616'") && qHtml.contains("· 3 questioned") && qHtml.contains("· 1 questioned"),
            "questioned HTML uses amber, never green: " + qHtml);
        // 0046: code-only drift leaves clean Decisions/Safety bars green (Drift · N badge & tab pinpoint the code drift)
        JsonObject codeDrift = JsonParser.parseString("{\"decisions\":[{\"answer\":\"pi * r**2\"}],\"safety\":[],"
            + "\"drift\":[{\"code\":\"ARCH005\",\"place\":\"code\",\"text\":\"illegal import\"}]}").getAsJsonObject();
        List<ArchvowProgress.Part> dp = ArchvowProgress.parts(codeDrift, false);
        check(said(dp).equals("decisions 1/1+;") && dp.get(0).fill() == 100 && ArchvowProgress.tooltip(dp).equals("Decisions made: 1/1"),
            "0046: code-only drift keeps clean Decisions 1/1 green: " + ArchvowProgress.tooltip(dp));
        // section-scoped drift (place=decisions) still turns Decisions amber with · drift
        JsonObject decDrift = JsonParser.parseString("{\"decisions\":[{\"answer\":\"pi * r**2\"}],\"safety\":[{\"status\":\"answered\"}],"
            + "\"drift\":[{\"code\":\"ARCH033\",\"place\":\"decisions\",\"text\":\"open decision\"}]}").getAsJsonObject();
        List<ArchvowProgress.Part> ddp = ArchvowProgress.parts(decDrift, false);
        check(said(ddp).equals("decisions 1/1-;safety 1/1+;") && ArchvowProgress.tooltip(ddp).equals("Decisions made: 1/1 · drift · Safety answered: 1/1"),
            "0046: decisions-place drift turns only Decisions amber: " + ArchvowProgress.tooltip(ddp));
        // 0083: Feature & Package 3-column meter cells use slim 6 px font-size:1pt &nbsp; cells with light/dark tracks (matching Component bar & VS Code)
        String mLight = ArchvowProgress.meterCellHtml("Components built", 5, 6, false, "", false, false);
        check(mLight.contains("height='6' bgcolor='#388A34' style='font-size:1pt'>&nbsp;</td>")
            && mLight.contains("height='6' bgcolor='#E3E5E8' style='font-size:1pt'>&nbsp;</td>")
            && !mLight.contains("#32353d") && !mLight.contains("#3c3f41"),
            "0083: light-mode meter cell uses slim 6px 1pt cells and light track: " + mLight);
        String mDark = ArchvowProgress.meterCellHtml("AI items reviewed (optional)", 1, 1, true, "", true, true);
        check(mDark.contains("width='100%' height='6' bgcolor='#E0A33A' style='font-size:1pt'>&nbsp;</td>")
            && mDark.contains("padding-right:0px"),
            "0083: dark-mode amber full meter cell uses slim 6px 1pt cell: " + mDark);
        System.out.println("OK: progress bar (decisions, safety, tasks, examples, questioned & drift)");
    }
}
