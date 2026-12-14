package io.github.vaneshik.sqlantipatterns.dbeaver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.jface.text.TextSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.IHandlerService;
import org.jkiss.dbeaver.model.connection.DBPConnectionConfiguration;
import org.jkiss.dbeaver.model.connection.DBPDriverLibrary;
import org.jkiss.dbeaver.model.exec.DBCExecutionPurpose;
import org.jkiss.dbeaver.model.exec.jdbc.JDBCSession;
import org.jkiss.dbeaver.model.runtime.VoidProgressMonitor;
import org.jkiss.dbeaver.registry.DataSourceDescriptor;
import org.jkiss.dbeaver.registry.DataSourceProviderRegistry;
import org.jkiss.dbeaver.registry.driver.DriverDescriptor;
import org.jkiss.dbeaver.runtime.DBWorkbench;
import org.jkiss.dbeaver.ui.editors.StringEditorInput;
import org.jkiss.dbeaver.ui.editors.sql.SQLEditor;

public final class WorkbenchSmoke implements IStartup {
    private static final String SQL = "SELECT DISTINCT c.id, c.name\nFROM smoke_customer c\n"
            + "JOIN smoke_orders o ON c.id = o.customer_id\nWHERE o.status = 'paid'";
    private static final String DIALECT_SQL = "SELECT DISTINCT ON (id) id, now()::timestamptz FROM events ORDER BY id";
    private static final String TWO_EDITS = "SELECT DISTINCT o.id, c.name\nFROM smoke_orders o\n"
            + "LEFT JOIN smoke_customer c\n  ON o.customer_id = c.id\nWHERE c.id > 0";
    private SQLEditor editor;
    private SQLEditor syntaxEditor;
    private String script;
    private long deadline;
    private int phase;

    @Override
    public void earlyStartup() {
        Display.getDefault().asyncExec(() -> {
            try {
                start();
            } catch (Throwable failure) {
                finish(failure);
            }
        });
    }

    private void start() throws Exception {
        var provider = DataSourceProviderRegistry.getInstance().getDataSourceProvider("postgresql");
        var driver = provider.createDriver((DriverDescriptor) provider.getDriver("postgres-jdbc"));
        driver.setDriverLibraries(List.of());
        driver.addDriverLibrary(System.getProperty("vkr.smoke.driver"), DBPDriverLibrary.FileType.jar);
        var configuration = new DBPConnectionConfiguration();
        configuration.setUrl(System.getProperty("vkr.smoke.url"));
        configuration.setHostName("127.0.0.1");
        configuration.setHostPort(System.getProperty("vkr.smoke.port"));
        configuration.setDatabaseName("postgres");
        configuration.setUserName(System.getProperty("vkr.smoke.user"));
        configuration.setUserPassword("");
        var registry = DBWorkbench.getPlatform().getWorkspace().getActiveProject().getDataSourceRegistry();
        var connection = new DataSourceDescriptor(registry, "vkr-smoke", driver, configuration);
        connection.setName("MVP PostgreSQL smoke test");
        connection.setSavePassword(true);
        registry.addDataSource(connection);
        connection.connect(new VoidProgressMonitor(), true, false);
        var context = connection.getDataSource().getDefaultInstance().getDefaultContext(new VoidProgressMonitor(), true);
        try (var session = (JDBCSession) context.openSession(new VoidProgressMonitor(), DBCExecutionPurpose.UTIL, "Test fixtures");
                var statement = session.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS smoke_customer (id integer PRIMARY KEY, name varchar(100));
                    CREATE TABLE IF NOT EXISTS smoke_orders (id integer PRIMARY KEY, customer_id integer, status varchar(20));
                    CREATE TABLE IF NOT EXISTS smoke_payment (id integer PRIMARY KEY, customer_id integer, paid_at timestamp);
                    CREATE TABLE IF NOT EXISTS smoke_lookup (tenant integer NOT NULL, code integer, UNIQUE(tenant, code));
                    """);
        }
        var page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
        script = "SELECT 42;\n" + SQL + ";\nSELECT 99;";
        editor = (SQLEditor) page.openEditor(new StringEditorInput("MVP smoke.sql", script, false, "UTF-8"),
                "org.jkiss.dbeaver.ui.editors.sql.SQLEditor");
        editor.setDataSourceContainer(connection);
        editor.getSelectionProvider().setSelection(new TextSelection(25, 0));
        require(EditorSnapshot.capture(editor).sql().strip().replaceFirst(";$", "").equals(SQL),
                "Caret extraction selected a different statement");
        editor.getSelectionProvider().setSelection(new TextSelection(11, SQL.length()));
        page.activate(editor);
        var handler = PlatformUI.getWorkbench().getService(IHandlerService.class);
        handler.executeCommand("io.github.vaneshik.sqlantipatterns.analyze", null);
        deadline = System.nanoTime() + 60_000_000_000L;
        Display.getDefault().timerExec(100, this::check);
    }

    private void check() {
        try {
            var page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            var view = (AnalysisView) page.findView(AnalysisView.ID);
            require(view != null, "Command did not open the analysis view");
            var tabs = controls(view.getSite().getShell()).stream().filter(control -> control instanceof TabFolder folder
                    && folder.getItemCount() == 4 && folder.getItem(0).getText().startsWith("Рекомендации"))
                    .map(TabFolder.class::cast).findFirst().orElseThrow();
            if (phase >= 8 && phase <= 10) {
                checkSyntax(tabs);
                return;
            }
            var controls = controls(tabs.getParent());
            var apply = button(controls, "Заменить запрос");
            var cancel = button(controls, "Отменить");
            var analyze = button(controls, "Анализировать");
            var preview = button(controls, "Сравнить SQL");
            if (cancel.getEnabled()) {
                require(System.nanoTime() < deadline, "Timed out waiting for analysis");
                Display.getDefault().timerExec(100, this::check);
                return;
            }
            var resultControls = controls((Composite) tabs.getItem(0).getControl());
            var findings = resultControls.stream().filter(Table.class::isInstance).map(Table.class::cast).findFirst().orElseThrow();
            var details = resultControls.stream().filter(StyledText.class::isInstance).map(StyledText.class::cast).findFirst().orElseThrow();
            require(analyze.isEnabled(), "Analyze did not become available after completion");
            if (phase == 1) {
                require(findings.getItemCount() == 0, "Non-findings appear in the recommendations list");
                require(!preview.isEnabled() && !apply.isEnabled(), "No-change query still offers an edit");
                require(details.getText().contains("не обнаружены"), "Missing empty state");
                reanalyze("SELECT /* DISTINCT */ DISTINCT code FROM smoke_lookup\nWHERE tenant=1 AND code IS NOT NULL", 11);
                return;
            }
            if (phase == 11) {
                require(findings.getItemCount() == 1 && findings.getItem(0).getText().contains("DISTINCT"),
                        "A symbolic-only repair was missing or duplicated");
                require(preview.isEnabled() && apply.isEnabled(), "Confirmed conditional key has no preview");
                require(details.getText().contains("UNIQUE") && details.getText().contains("tenant")
                                && details.getText().contains("code") && details.getText().contains("NULL"),
                        "Missing key explanation: " + details.getText());
                screenshot(view, "conditional-key");
                var location = controls.stream().filter(Link.class::isInstance).map(Link.class::cast)
                        .filter(link -> link.getText().contains("DISTINCT · стр.")).findFirst().orElseThrow();
                location.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                var selection = (org.eclipse.jface.text.ITextSelection) editor.getSelectionProvider().getSelection();
                require(selection.getOffset() == editor.getDocument().get().lastIndexOf("DISTINCT")
                        && selection.getLength() == "DISTINCT".length(), "Source link selected the comment");
                reanalyze("SELECT DISTINCT code FROM smoke_lookup WHERE tenant=1", 12);
                return;
            }
            if (phase == 12) {
                require(findings.getItemCount() == 0 && !apply.isEnabled() && !preview.isEnabled(),
                        "Nullable key used as unconditional proof");
                reanalyze(TWO_EDITS, 13);
                return;
            }
            if (phase == 13) {
                preview.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                var first = button(controls, "Только первый шаг");
                require(first.isVisible() && !first.getSelection(), "Missing choice of verified edits");
                var texts = controls((Composite) tabs.getItem(1).getControl()).stream()
                        .filter(StyledText.class::isInstance).map(StyledText.class::cast).filter(Control::isVisible).toList();
                require(texts.stream().anyMatch(t -> t.getText().contains("INNER JOIN")
                        && !t.getText().contains("DISTINCT")), "Full edit did not change both operators");
                first.setSelection(true);
                first.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                String exact = TWO_EDITS.replace("DISTINCT ", "");
                require(texts.stream().anyMatch(t -> t.getText().equals(exact)), "First edit was not previewed");
                screenshot(view, "first-step");
                apply.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(editor.getDocument().get().equals(exact), "Applying the first edit also changed JOIN");
                editor.getTextViewer().getUndoManager().undo();
                require(editor.getDocument().get().equals(TWO_EDITS), "Undo of the first edit failed");
                reanalyze("SELECT DISTINCT id FROM smoke_customer WHERE id = ?", 14);
                return;
            }
            if (phase == 14) {
                require(!apply.isEnabled() && !preview.isEnabled(), "Invalid PostgreSQL edit was offered");
                var scope = resultControls.stream().filter(Link.class::isInstance).map(Link.class::cast).findFirst().orElseThrow();
                scope.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(details.getText().contains("Правка отклонена при проверке PostgreSQL"),
                        "Missing reason for rejecting SQL: " + details.getText());
                reanalyze("SELECT DISTINCT id FROM smoke_orders\nWHERE 12 / customer_id > 0 LIMIT 1", 15);
                return;
            }
            if (phase == 15) {
                require(!apply.isEnabled() && !preview.isEnabled() && findings.getItemCount() == 0,
                        "A failing filter was allowed to move past LIMIT");
                require(details.getText().contains("LIMIT") && details.getText().contains("ошибку"),
                        "The evaluation risk is hidden: " + details.getText());
                screenshot(view, "unsafe-limit");
                reanalyze("WITH totals AS MATERIALIZED (SELECT count(*) AS n FROM smoke_orders) "
                        + "SELECT c.* FROM smoke_customer c CROSS JOIN totals t WHERE t.n >= 0", 16);
                return;
            }
            if (phase == 16) {
                require(preview.isEnabled() && apply.isEnabled()
                        && findings.getItemCount() == 1 && findings.getItem(0).getText().contains("CROSS JOIN"),
                        "Missing scalar aggregate diagnosis: " + details.getText());
                apply.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(editor.getDocument().get().equals("SELECT c.* FROM smoke_customer c"),
                        "Unexpected source edit: " + editor.getDocument().get());
                editor.getTextViewer().getUndoManager().undo();
                require(editor.getDocument().get().contains("AS MATERIALIZED"), "Undo lost CTE materialization");
                reanalyze("SELECT COUNT(DISTINCT id) AS n FROM smoke_customer", 17);
                return;
            }
            if (phase == 17) {
                require(preview.isEnabled() && apply.isEnabled() && findings.getItemCount() == 1
                        && findings.getItem(0).getText().contains("внутри COUNT"), "Missing aggregate diagnosis");
                apply.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(editor.getDocument().get().equals("SELECT COUNT(*) AS n FROM smoke_customer"),
                        "Unexpected aggregate edit: " + editor.getDocument().get());
                editor.getTextViewer().getUndoManager().undo();
                require(editor.getDocument().get().contains("COUNT(DISTINCT id)"), "Undo lost aggregate modifier");
                reanalyze("SELECT c.id,COUNT(o.id),COUNT(p.id) FROM smoke_customer c "
                        + "LEFT JOIN smoke_orders o ON o.customer_id=c.id "
                        + "LEFT JOIN smoke_payment p ON p.customer_id=c.id GROUP BY c.id", 18);
                return;
            }
            if (phase == 18) {
                require(!apply.isEnabled() && !preview.isEnabled() && findings.getItemCount() == 1
                        && findings.getItem(0).getText().startsWith("Риск") && details.getText().contains("2 × 3"),
                        "Fanout warning or edit boundary missing: " + details.getText());
                screenshot(view, "fanout");
                reanalyze("SELECT id FROM smoke_payment WHERE date_trunc('day', paid_at)='2024-02-29'", 19);
                return;
            }
            if (phase == 19) {
                require(!apply.isEnabled() && !preview.isEnabled() && findings.getItemCount() == 1
                        && findings.getItem(0).getText().startsWith("Стоимость")
                        && details.getText().contains("2024-03-01"), "Calendar advice missing: " + details.getText());
                reanalyze("SELECT o.id, (SELECT c.name FROM smoke_customer c WHERE c.id=o.customer_id) AS buyer, "
                        + "(SELECT c.id FROM smoke_customer c WHERE c.id=o.customer_id) AS buyer_id FROM smoke_orders o", 20);
                return;
            }
            if (phase == 20) {
                require(apply.isEnabled() && preview.isEnabled() && findings.getItemCount() == 1
                        && findings.getItem(0).getText().startsWith("Правка"), "Missing scalar lookup rewrite");
                apply.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(editor.getDocument().get().contains("LEFT JOIN"), "Lookup not replaced");
                editor.getTextViewer().getUndoManager().undo();
                require(editor.getDocument().get().contains("SELECT c.name"), "Undo lost scalar subquery");
                reanalyze("SELECT id FROM smoke_customer UNION SELECT id FROM smoke_orders", 2);
                return;
            }
            if (phase == 2) {
                var scope = resultControls.stream().filter(Link.class::isInstance).map(Link.class::cast).findFirst().orElseThrow();
                require(scope.getText().contains("(1)"), "Unsupported rule is hidden without an explanation");
                scope.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(details.getText().contains("операций над множествами"), "Scope link did not explain the limitation");
                reanalyze("SELECT missing_column FROM smoke_customer", 3);
                return;
            }
            if (phase == 3) {
                require(controls.stream().anyMatch(control -> control instanceof Label label
                        && label.getText().equals("Не удалось проверить запрос.")), "Missing error state");
                require(details.getText().contains("missing_column"), "SQL error did not reach the user");
                require(!apply.isEnabled(), "Error state permits applying a previous result");
                var syntaxLink = resultControls.stream().filter(Link.class::isInstance).map(Link.class::cast).findFirst().orElseThrow();
                require(syntaxLink.getText().contains("проверку синтаксиса"), "Calcite error did not offer syntax inspection");
                syntaxLink.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(tabs.getSelectionIndex() == 3 && tabs.getItem(3).getText().equals("Синтаксис"),
                        "Syntax link did not open the syntax tab");
                reanalyze(SQL, 4);
                cancel.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                return;
            }
            if (phase == 4) {
                require(controls.stream().anyMatch(control -> control instanceof Label label
                        && label.getText().equals("Анализ отменён.")), "Cancelled result was replaced by a late callback");
                require(!apply.isEnabled() && findings.getItemCount() == 0, "Cancelled analysis exposed a result");
                reanalyze(SQL, 5);
                return;
            }
            require(apply.isEnabled(), "Analysis did not produce the expected correction");
            require(findings.getItemCount() == 1 && findings.getItem(0).getText().contains("DISTINCT"), "Missing finding");
            if (phase == 5) {
                syntaxEditor = (SQLEditor) page.openEditor(new StringEditorInput("Dialect smoke.sql", "", false, "UTF-8"),
                        "org.jkiss.dbeaver.ui.editors.sql.SQLEditor");
                syntaxEditor.setDataSourceContainer(null);
                require(syntaxEditor.getExecutionContext() == null || !syntaxEditor.getExecutionContext().isConnected(),
                        "Syntax smoke requires an editor without a live connection");
                syntaxEditor.getDocument().set("SELECT * FROM;\n" + DIALECT_SQL + ";\nSELECT * FROM;");
                syntaxEditor.getSelectionProvider().setSelection(new TextSelection(15, DIALECT_SQL.length()));
                page.activate(syntaxEditor);
                PlatformUI.getWorkbench().getService(IHandlerService.class)
                        .executeCommand("io.github.vaneshik.sqlantipatterns.analyze", null);
                var syntaxControls = controls((Composite) tabs.getItem(3).getControl());
                var dialect = syntaxControls.stream().filter(Combo.class::isInstance).map(Combo.class::cast).findFirst().orElseThrow();
                require(dialect.getText().equals("postgres"), "PostgreSQL is not the default syntax dialect");
                phase = 8;
                deadline = System.nanoTime() + 60_000_000_000L;
                Display.getDefault().timerExec(100, this::check);
                return;
            }
            var browser = controls.stream().filter(Browser.class::isInstance).map(Browser.class::cast).findFirst().orElseThrow();
            if (!Boolean.TRUE.equals(browser.evaluate("return !!window.showPlan && document.querySelectorAll('.node').length > 0;"))) {
                require(System.nanoTime() < deadline, "Embedded graph did not load");
                Display.getDefault().timerExec(100, this::check);
                return;
            }
            if (phase == 6) {
                if (browser.getSize().y < 300) {
                    require(System.nanoTime() < deadline, "Expanded plan did not receive its viewport");
                    Display.getDefault().timerExec(100, this::check);
                    return;
                }
                require(((Number) browser.evaluate("return parseInt(document.querySelector('.graph-scale').textContent, 10);")).intValue() >= 75,
                        "Expanded graph kept the reduced scale of the small pane");
                screenshot(view, "plan-expanded");
                button(controls, "Развернуть / свернуть").notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                phase = 7;
                Display.getDefault().timerExec(300, this::check);
                return;
            }
            if (phase == 0) {
                require(tabs.getSelectionIndex() == 0 && !apply.isVisible(), "Initial view bypasses the recommendations and preview");
                String explanation = details.getText();
                require(explanation.contains("EXISTS"), "Recommendation is missing its next action");
                screenshot(view, "recommendations");
                button(controls, "Показать в плане").notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(tabs.getSelectionIndex() == 2, "Plan action did not open its tab");
                require(((Number) browser.evaluate("return document.querySelectorAll('.node').length;")).intValue() == 6,
                        "Graph does not contain all plan nodes");
                require(((Number) browser.evaluate("return document.querySelectorAll('.matched > .node').length;")).intValue() == 4,
                        "Graph does not highlight the matching subtree");
                require(((Number) browser.evaluate("return document.querySelectorAll('.tree ul').length;")).intValue() == 4,
                        "Plan connections are missing");
                browser.execute("document.querySelector('.node').click();");
                require(browser.evaluate("return document.querySelector('#selected-title').textContent;").toString().contains("LogicalAggregate"),
                        "Graph selection did not inspect the clicked node");
                require(details.getText().equals(explanation), "Inspecting a node erased the recommendation");
                browser.execute("document.querySelector('[aria-label=\"Масштаб 100%\"]').click();");
                require(browser.evaluate("return document.querySelector('.graph-scale').textContent;").equals("100%"), "Zoom reset did not work");
                browser.execute("document.querySelector('[aria-label=\"Увеличить масштаб\"]').click();");
                require(browser.evaluate("return document.querySelector('.graph-scale').textContent;").equals("120%"), "Graph zoom did not work");
                var version = controls.stream().filter(Combo.class::isInstance).map(Combo.class::cast).findFirst().orElseThrow();
                version.select(1);
                version.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                require(browser.evaluate("return document.querySelector('#selected-title').textContent;").toString().contains("LogicalProject"),
                        "After selection did not rebuild the graph");
                require(Boolean.TRUE.equals(browser.evaluate("return [...document.querySelectorAll('.node strong')].some(n => n.textContent.includes('EXISTS'));")),
                        "EXISTS subquery is missing from the graph");
                version.select(0);
                version.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                browser.execute("document.querySelector('[aria-label=\"Показать весь план\"]').click();");
                browser.execute("planGraph.render({id: 999, type: 'LogicalValues', attributes: {text: '<img src=x onerror=alert(1)>'}, fields: [], inputs: [], subqueries: []}, [], []);");
                require(Boolean.TRUE.equals(browser.evaluate("return document.querySelectorAll('img').length === 0 && document.querySelector('.node span').textContent.includes('<img');")),
                        "SQL expressions were interpreted as HTML");
                version.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                button(controls, "Развернуть / свернуть").notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                phase = 6;
                Display.getDefault().timerExec(300, this::check);
                return;
            }
            require(Boolean.TRUE.equals(browser.evaluate("return (() => { const n = document.querySelector('.node[aria-pressed=true]').getBoundingClientRect(); const v = document.querySelector('.tree-scroll').getBoundingClientRect(); return n.top >= v.top && n.bottom <= v.bottom && n.left >= v.left && n.right <= v.right; })();")),
                    "Selected node is clipped after restoring the small pane");
            screenshot(view, "plan");
            preview.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
            require(tabs.getSelectionIndex() == 1 && apply.isVisible(), "Preview did not reveal the apply action");
            var sqlTexts = controls((Composite) tabs.getItem(1).getControl()).stream()
                    .filter(StyledText.class::isInstance).map(StyledText.class::cast).filter(Control::isVisible).toList();
            require(sqlTexts.stream().anyMatch(text -> text.getText().equals(SQL)), "Diff lost the source SQL");
            var rewritten = sqlTexts.stream().filter(text -> text.getText().contains("EXISTS")).findFirst().orElseThrow();
            var original = sqlTexts.stream().filter(text -> text.getText().equals(SQL)).findFirst().orElseThrow();
            require(original.toDisplay(0, 0).x < rewritten.toDisplay(0, 0).x, "SQL comparison must show before on the left");
            require(sqlTexts.stream().noneMatch(StyledText::getEditable), "Diff should be read-only");
            String replacement = rewritten.getText();
            screenshot(view, "sql-diff");
            var source = EditorSnapshot.capture(editor);
            apply.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
            require(editor.getDocument().get().equals("SELECT 42;\n" + replacement + ";\nSELECT 99;"),
                    "Applied SQL differs from the preview or changed adjacent statements");
            editor.getTextViewer().getUndoManager().undo();
            require(editor.getDocument().get().equals(script), "Undo did not restore the whole source");
            editor.getDocument().replace(0, 0, "-- changed\n");
            require(!apply.isEnabled(), "Edited source still allows apply");
            try {
                source.apply("SELECT 0");
                throw new AssertionError("Stale result overwrote edited SQL");
            } catch (IllegalStateException expected) {
                require(editor.getDocument().get().startsWith("-- changed"), "Stale text was replaced");
            }
            reanalyze("SELECT id FROM smoke_customer", 1);
        } catch (Throwable failure) {
            finish(failure);
        }
    }

    private void checkSyntax(TabFolder tabs) {
        var controls = controls((Composite) tabs.getItem(3).getControl());
        var output = controls.stream().filter(StyledText.class::isInstance).map(StyledText.class::cast).findFirst().orElseThrow();
        if (button(controls, "Отменить проверку").getEnabled()) {
            require(System.nanoTime() < deadline, "Timed out waiting for syntax inspection");
            Display.getDefault().timerExec(100, this::check);
            return;
        }
        require(tabs.getSelectionIndex() == 3, "Syntax inspection moved away from its tab");
        require(!output.getEditable(), "Syntax report should be read-only");
        if (phase == 8) {
            require(!button(controls(tabs.getParent()), "Анализировать").isVisible(),
                    "A different editor's analysis header is visible in the syntax tab");
            require(output.getText().contains("Синтаксис разобран.") && output.getText().contains("TIMESTAMPTZ"),
                    "PostgreSQL syntax report did not recognize the selected extension: " + output.getText());
            require(syntaxEditor.getDocument().get().equals("SELECT * FROM;\n" + DIALECT_SQL + ";\nSELECT * FROM;"),
                    "Syntax inspection changed the editor");
            screenshot((AnalysisView) PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage()
                    .findView(AnalysisView.ID), "syntax");
            runSyntax(tabs, "SELECT * FROM", 0, "SELECT * FROM".length(), 9);
            return;
        }
        if (phase == 9) {
            require(output.getText().startsWith("Ошибка разбора SQL."), "Syntax error did not reach the tab: " + output.getText());
            runSyntax(tabs, DIALECT_SQL, 0, DIALECT_SQL.length(), 10);
            syntaxEditor.getDocument().set("SELECT 1");
            return;
        }
        require(output.getText().contains("изменил") && !output.getText().contains("TIMESTAMPTZ"),
                "Outdated syntax inspection was displayed: " + output.getText());
        finish(null);
    }

    private void runSyntax(TabFolder tabs, String sql, int offset, int length, int nextPhase) {
        phase = nextPhase;
        syntaxEditor.getDocument().set(sql);
        syntaxEditor.getSelectionProvider().setSelection(new TextSelection(offset, length));
        button(controls((Composite) tabs.getItem(3).getControl()), "Проверить синтаксис")
                .notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
        deadline = System.nanoTime() + 60_000_000_000L;
        Display.getDefault().timerExec(100, this::check);
    }

    private void reanalyze(String sql, int nextPhase) throws Exception {
        phase = nextPhase;
        editor.getDocument().set(sql);
        editor.getSelectionProvider().setSelection(new TextSelection(0, sql.length()));
        var page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
        var view = (AnalysisView) page.findView(AnalysisView.ID);
        page.activate(view);
        button(controls(view.getSite().getShell()), "Анализировать")
                .notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
        deadline = System.nanoTime() + 60_000_000_000L;
        Display.getDefault().timerExec(250, this::check);
    }

    private static Button button(List<Control> controls, String text) {
        return controls.stream().filter(control -> control instanceof Button button && button.getText().equals(text))
                .map(Button.class::cast).findFirst().orElseThrow();
    }

    private static void screenshot(AnalysisView view, String name) {
        var shell = view.getSite().getShell();
        shell.layout(true, true);
        shell.update();
        var size = shell.getSize();
        var image = new Image(shell.getDisplay(), size.x, size.y);
        var graphics = new GC(image);
        try {
            if (shell.print(graphics)) {
                var loader = new ImageLoader();
                loader.data = new org.eclipse.swt.graphics.ImageData[] {image.getImageData()};
                loader.save(System.getProperty("vkr.smoke.result") + "-" + name + ".png", SWT.IMAGE_PNG);
            }
        } finally {
            graphics.dispose();
            image.dispose();
        }
    }

    private static List<Control> controls(Composite parent) {
        List<Control> result = new ArrayList<>();
        for (Control child : parent.getChildren()) {
            result.add(child);
            if (child instanceof Composite composite) {
                result.addAll(controls(composite));
            }
        }
        return result;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private void finish(Throwable failure) {
        try {
            String result = "PASS — command, PostgreSQL metadata, recommendations, native SQL diff, graph nodes and edges, subtree highlighting, "
                    + "node selection, zoom, expand, SQL text escaping, before/after graph with EXISTS, caret, selection, preview/apply equality, Undo, stale edit, panel reanalysis, "
                    + "conditional UNIQUE, AST source selection, first-step preview and apply, MATERIALIZED count removal, COUNT(DISTINCT key), PostgreSQL edit rejection, "
                    + "fanout warning, calendar cost advice, scalar lookup apply/undo, "
                    + "empty/scope/error states, cancellation and recovery, PostgreSQL syntax in a disconnected editor, syntax error and stale check\n";
            if (failure != null) {
                var writer = new java.io.StringWriter();
                failure.printStackTrace(new java.io.PrintWriter(writer));
                result = "FAIL\n" + writer;
            }
            Files.writeString(Path.of(System.getProperty("vkr.smoke.result")), result);
        } catch (Exception exception) {
            exception.printStackTrace();
        }
        var page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
        if (syntaxEditor != null) {
            page.closeEditor(syntaxEditor, false);
        }
        if (editor != null) {
            page.closeEditor(editor, false);
        }
        DBWorkbench.getPlatform().getPreferenceStore().setValue("org.jkiss.dbeaver.core.confirm.exit", "never");
        PlatformUI.getWorkbench().close();
    }
}
