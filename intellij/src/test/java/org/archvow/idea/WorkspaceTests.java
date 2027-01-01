package org.archvow.idea;

/**
 * Runs every test of the workspace's plain classes ({@code ./gradlew workspaceTest}, headless): each
 * test is a main() that throws on its first failure. The panel itself needs a running IDE
 * ({@code ./gradlew runIde}).
 */
public final class WorkspaceTests {
    private static final String[] NONE = new String[0];
    private static int passed;

    private interface Test {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        run("ArchitectureViewRegression", () -> ArchitectureViewRegression.main(NONE));
        run("ResponsiveViewsRegression", () -> ResponsiveViewsRegression.main(NONE));
        run("AnswerEditorRegression", () -> AnswerEditorRegression.main(NONE));
        run("ArchvowDataViewSmoke", () -> ArchvowDataViewSmoke.main(NONE));
        run("BriefsRegression", () -> BriefsRegression.main(NONE));
        run("ButtonHoverRegression", () -> ButtonHoverRegression.main(NONE));
        run("CheckActionsRegression", () -> CheckActionsRegression.main(NONE));
        run("ComponentTreeRegression", () -> ComponentTreeRegression.main(NONE));
        run("CommandPrefillRegression", () -> CommandPrefillRegression.main(NONE));
        run("CommandFormLayoutRegression", () -> CommandFormLayoutRegression.main(NONE));
        run("GenericUiRegression", () -> GenericUiRegression.main(NONE));
        run("CompactViewsRegression", () -> CompactViewsRegression.main(NONE));
        run("DetailAndLogRegression", () -> DetailAndLogRegression.main(NONE));
        run("EditorTabLookRegression", () -> EditorTabLookRegression.main(NONE));
        run("GlobalCatalogRegression", () -> GlobalCatalogRegression.main(NONE));
        run("GuidanceRegression", () -> GuidanceRegression.main(NONE));
        run("ChoicesRegression", () -> ChoicesRegression.main(NONE));
        run("InitWizardRegression", () -> InitWizardRegression.main(NONE));
        run("InlineCommandRegression", () -> InlineCommandRegression.main(NONE));
        run("InstallRegression", () -> InstallRegression.main(NONE));
        run("LaunchCommandRegression", () -> LaunchCommandRegression.main(NONE));
        run("TrustRegression", () -> TrustRegression.main(NONE));
        run("FindArchvowRegression", () -> FindArchvowRegression.main(NONE));
        run("PythonsRegression", () -> PythonsRegression.main(NONE));
        run("SettingsTextRegression", () -> SettingsTextRegression.main(NONE));
        run("InitTargetRegression", () -> InitTargetRegression.main(NONE));
        run("HintFieldRegression", () -> HintFieldRegression.main(NONE));
        run("AgentPickerRegression", () -> AgentPickerRegression.main(NONE));
        run("PastedErrorRegression", () -> PastedErrorRegression.main(NONE));
        run("PlatformApiRegression", () -> PlatformApiRegression.main(NONE));
        run("TryItRegression", () -> TryItRegression.main(NONE));
        run("MotionRegression", () -> MotionRegression.main(NONE));
        run("NativeChecksAndRulesRegression", () -> NativeChecksAndRulesRegression.main(NONE));
        run("NavigationTabsRegression", () -> NavigationTabsRegression.main(NONE));
        run("BackNavigationRegression", () -> BackNavigationRegression.main(NONE));
        run("CompactButtonsRegression", () -> CompactButtonsRegression.main(NONE));
        run("DismissibleMessagesRegression", () -> DismissibleMessagesRegression.main(NONE));
        run("ProgressRegression", () -> ProgressRegression.main(NONE));
        run("ProjectReadinessRegression", () -> ProjectReadinessRegression.main(NONE));
        run("ProjectFolderRevealRegression", () -> ProjectFolderRevealRegression.main(NONE));
        run("ResponsiveOverflowRegression", () -> ResponsiveOverflowRegression.main(NONE));
        run("ResponsiveActionLayoutsRegression", () -> ResponsiveActionLayoutsRegression.main(NONE));
        run("ArchvowResultExpansionRegression", () -> ArchvowResultExpansionRegression.main(NONE));
        run("ResultFormatterRegression", () -> ResultFormatterRegression.main(NONE));
        run("HtmlFileIconsRegression", () -> HtmlFileIconsRegression.main(NONE));
        run("RuleDocsRegression", () -> RuleDocsRegression.main(NONE));
        run("SafetyAndActionsRegression", () -> SafetyAndActionsRegression.main(NONE));
        run("SafetyFormRegression", () -> SafetyFormRegression.main(NONE));
        run("SafetyEditRegression", () -> SafetyEditRegression.main(NONE));
        run("FormsRegression", () -> FormsRegression.main(NONE));
        run("FeatureViewRegression", () -> FeatureViewRegression.main(NONE));
        run("BriefFilesRegression", () -> BriefFilesRegression.main(NONE));
        run("PlanRegression", () -> PlanRegression.main(NONE));
        run("OverviewRegression", () -> OverviewRegression.main(NONE));  // 0018: it was never run
        run("FilePlanRegression", () -> FilePlanRegression.main(NONE));
        run("AiSkillsRegression", () -> AiSkillsRegression.main(NONE));
        run("SkillFormRegression", () -> SkillFormRegression.main(NONE));
        run("LoadChainRegression", () -> LoadChainRegression.main(NONE));
        run("WorkspaceAnswerRegression", () -> WorkspaceAnswerRegression.main(NONE));
        run("TemplatesRegression", () -> TemplatesRegression.main(NONE));
        run("CompatRegression", () -> CompatRegression.main(NONE));
        run("WalksRegression", () -> WalksRegression.main(NONE));
        run("ListFilterRegression", () -> ListFilterRegression.main(NONE));
        run("SplitViewRegression", () -> SplitViewRegression.main(NONE));
        run("DraftBoxRegression", () -> DraftBoxRegression.main(NONE));
        run("StatusPaletteRegression", () -> StatusPaletteRegression.main(NONE));
        run("TaskPromptRegression", () -> TaskPromptRegression.main(NONE));
        run("UsesAndFileRegression", () -> UsesAndFileRegression.main(NONE));
        run("ExamplesAndSearchRegression", () -> ExamplesAndSearchRegression.main(NONE));
        run("TerminalRegression", () -> TerminalRegression.main(NONE));
        run("TextDialogRegression", () -> TextDialogRegression.main(NONE));
        run("TextSizeRegression", () -> TextSizeRegression.main(NONE));
        run("ToolWindowLayoutRegression", () -> ToolWindowLayoutRegression.main(NONE));
        run("UiPolishRegression", () -> UiPolishRegression.main(NONE));
        run("ViewNavigationRegression", () -> ViewNavigationRegression.main(NONE));
        run("VersionRegression", () -> VersionRegression.main(NONE));
        run("OutputRegression", () -> OutputRegression.main(NONE));
        run("CliResultRegression", () -> CliResultRegression.main(NONE));
        run("VowViewerRegression", () -> VowViewerRegression.main(NONE));
        run("VowWatcherRegression", () -> VowWatcherRegression.main(NONE));
        run("WslRegression", () -> WslRegression.main(NONE));
        run("DevContainerRegression", () -> DevContainerRegression.main(NONE));
        run("PromptPreviewRegression", () -> PromptPreviewRegression.main(NONE));
        run("AdoptFlowRegression", () -> AdoptFlowRegression.main(NONE));
        run("FileGuideRegression", () -> FileGuideRegression.main(NONE));
        System.out.println("workspace tests: " + passed + " test classes passed");
        // 1.4.2: done - end the JVM now. Headless Swing stays up while its event queue gets events (a form's
        // running clock, an animation's timer): the JVM lingered minutes after this line, and CI waited on it.
        System.exit(0);
    }

    private static void run(String name, Test test) throws Exception {
        try {
            test.run();
            passed++;
        } catch (Exception | AssertionError e) {
            throw new AssertionError(name + " failed: " + e.getMessage(), e);
        }
    }
}
