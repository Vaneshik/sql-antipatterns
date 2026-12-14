package io.github.vaneshik.sqlantipatterns.dbeaver;

import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PropertyAnalysis;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.IEncodedStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.contentmergeviewer.TextMergeViewer;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.ui.part.ViewPart;

public final class AnalysisView extends ViewPart {
    public static final String ID = "io.github.vaneshik.sqlantipatterns.view";
    private Label status;
    private Label sourceLabel;
    private Link sourceLink;
    private Label changeSummary;
    private Button analyze;
    private Button cancel;
    private Button preview;
    private Button showInPlan;
    private Button apply;
    private Button firstStep;
    private TabFolder tabs;
    private TabItem recommendationsTab;
    private TabItem syntaxTab;
    private SyntaxPane syntax;
    private SashForm results;
    private Table findings;
    private StyledText details;
    private Link scope;
    private TextMergeViewer comparison;
    private Combo planVersion;
    private PlanGraph graph;
    private EditorSnapshot source;
    private Analyzer.Result advice;
    private Job job;
    private long generation;
    private final IDocumentListener edits = new IDocumentListener() {
        public void documentAboutToBeChanged(DocumentEvent event) { }
        public void documentChanged(DocumentEvent event) {
            if (!status.isDisposed()) {
                apply.setEnabled(false);
                sourceLink.setEnabled(false);
                setStatus("Запрос изменён. Повторите анализ.");
            }
        }
    };

    @Override
    public void createPartControl(Composite parent) {
        parent.setLayout(new GridLayout(1, false));
        var toolbar = new Composite(parent, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        toolbar.setLayout(new GridLayout(3, false));
        analyze = new Button(toolbar, SWT.PUSH);
        analyze.setText("Анализировать");
        analyze.setToolTipText("Проверить выделенный запрос или запрос под курсором активного SQL-редактора.");
        analyze.addListener(SWT.Selection, event -> AnalyzeHandler.analyze(getSite().getWorkbenchWindow()));
        cancel = new Button(toolbar, SWT.PUSH);
        cancel.setText("Отменить");
        cancel.setEnabled(false);
        cancel.addListener(SWT.Selection, event -> {
            if (job != null) {
                job.cancel();
            }
            cancelled(generation);
            generation++;
        });
        status = new Label(toolbar, SWT.WRAP);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        status.setText("Подключите SQL-редактор к PostgreSQL.");
        var sourceRow = new Composite(parent, SWT.NONE);
        var sourceLayout = new GridLayout(2, false);
        sourceLayout.marginHeight = sourceLayout.marginWidth = 0;
        sourceRow.setLayout(sourceLayout);
        sourceRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        sourceLabel = new Label(sourceRow, SWT.WRAP);
        sourceLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        sourceLabel.setText("Выделите один запрос или поставьте в него курсор.");
        sourceLink = new Link(sourceRow, SWT.NONE);
        sourceLink.addListener(SWT.Selection, event -> {
            if (advice == null || advice.sourceMatch() == null || !source.isCurrent()) {
                sourceLink.setEnabled(false);
                setStatus("Запрос или подключение изменились. Повторите анализ.");
                return;
            }
            source.editor().selectAndReveal(source.offset() + advice.sourceMatch().offset(), "DISTINCT".length());
            source.editor().setFocus();
        });
        tabs = new TabFolder(parent, SWT.NONE);
        tabs.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        var recommendations = new Composite(tabs, SWT.NONE);
        recommendations.setLayout(new GridLayout(1, false));
        results = new SashForm(recommendations, SWT.HORIZONTAL);
        results.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        findings = new Table(results, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL);
        details = new StyledText(results, SWT.BORDER | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
        details.setText("После анализа здесь появятся рекомендации и условия их применимости.");
        findings.addListener(SWT.Selection, event -> showFinding());
        findings.addListener(SWT.DefaultSelection, event -> {
            if (preview.isEnabled()) {
                tabs.setSelection(1);
            }
        });
        results.setWeights(34, 66);
        var actions = new Composite(recommendations, SWT.NONE);
        actions.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        actions.setLayout(new GridLayout(3, false));
        preview = new Button(actions, SWT.PUSH);
        preview.setText("Сравнить SQL");
        preview.setEnabled(false);
        preview.addListener(SWT.Selection, event -> tabs.setSelection(1));
        showInPlan = new Button(actions, SWT.PUSH);
        showInPlan.setText("Показать в плане");
        showInPlan.setEnabled(false);
        showInPlan.addListener(SWT.Selection, event -> {
            planVersion.select(0);
            renderPlan();
            tabs.setSelection(2);
        });
        scope = new Link(actions, SWT.NONE);
        scope.setLayoutData(new GridData(SWT.END, SWT.CENTER, true, false));
        scope.addListener(SWT.Selection, event -> {
            if (advice == null) {
                inspectSyntax();
                return;
            }
            findings.deselectAll();
            showInPlan.setEnabled(false);
            details.setText(advice.rules().stream().filter(rule -> rule.status() == Analyzer.Status.UNSUPPORTED)
                    .map(rule -> rule.title() + "\n" + rule.explanation()).collect(Collectors.joining("\n\n")));
        });
        recommendationsTab = new TabItem(tabs, SWT.NONE);
        recommendationsTab.setText("Рекомендации");
        recommendationsTab.setControl(recommendations);

        var sql = new Composite(tabs, SWT.NONE);
        sql.setLayout(new GridLayout(1, false));
        var sqlActions = new Composite(sql, SWT.NONE);
        sqlActions.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        sqlActions.setLayout(new GridLayout(3, false));
        apply = new Button(sqlActions, SWT.PUSH);
        apply.setText("Заменить запрос");
        apply.setToolTipText("Вставить показанную версию SQL. Отмена доступна в редакторе.");
        apply.setEnabled(false);
        apply.addListener(SWT.Selection, event -> {
            try {
                source.apply(selectedEdit().sql());
                apply.setEnabled(false);
                setStatus("Исправление применено. Undo доступен в SQL-редакторе.");
            } catch (Exception exception) {
                MessageDialog.openError(getSite().getShell(), "SQL-антипаттерны", exception.getMessage());
            }
        });
        firstStep = new Button(sqlActions, SWT.CHECK);
        firstStep.setText("Только первый шаг");
        firstStep.setToolTipText("Сравнить и применить первую проверенную версию SQL без последующих изменений.");
        firstStep.setLayoutData(new GridData());
        firstStep.addListener(SWT.Selection, event -> {
            renderComparison();
            renderPlan();
        });
        showFirstStep(false);
        changeSummary = new Label(sqlActions, SWT.WRAP);
        changeSummary.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        changeSummary.setText("Сначала выполните анализ запроса.");
        var config = new CompareConfiguration();
        config.setLeftEditable(false);
        config.setRightEditable(false);
        config.setLeftLabel("Исходный SQL");
        config.setRightLabel("Исправленный SQL");
        config.setProperty(CompareConfiguration.MIRRORED, false);
        comparison = new TextMergeViewer(sql, SWT.NONE, config);
        comparison.getControl().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        comparison.getControl().addDisposeListener(event -> config.dispose());
        var sqlTab = new TabItem(tabs, SWT.NONE);
        sqlTab.setText("SQL до / после");
        sqlTab.setControl(sql);

        var plan = new Composite(tabs, SWT.NONE);
        plan.setLayout(new GridLayout(1, false));
        var planActions = new Composite(plan, SWT.NONE);
        planActions.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        planActions.setLayout(new GridLayout(2, false));
        planVersion = new Combo(planActions, SWT.READ_ONLY);
        planVersion.setItems("Исходный запрос", "Исправленный запрос");
        planVersion.select(0);
        planVersion.setEnabled(false);
        planVersion.addListener(SWT.Selection, event -> renderPlan());
        var expand = new Button(planActions, SWT.PUSH);
        expand.setText("Развернуть / свернуть");
        expand.setLayoutData(new GridData(SWT.END, SWT.CENTER, true, false));
        expand.addListener(SWT.Selection, event -> getSite().getPage().toggleZoom(getSite().getPage().getReference(this)));
        graph = new PlanGraph(plan);
        graph.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        var planTab = new TabItem(tabs, SWT.NONE);
        planTab.setText("Логический план");
        planTab.setControl(plan);

        syntax = new SyntaxPane(tabs, getSite().getPage());
        syntaxTab = new TabItem(tabs, SWT.NONE);
        syntaxTab.setText("Синтаксис");
        syntaxTab.setControl(syntax);
        tabs.addListener(SWT.Selection, event -> {
            showAnalysisHeader(event.item != syntaxTab);
            if (event.item == syntaxTab) {
                syntax.loadDialects();
            }
        });
    }

    void inspectSyntax() {
        tabs.setSelection(syntaxTab);
        showAnalysisHeader(false);
        syntax.inspect();
    }

    private void showAnalysisHeader(boolean visible) {
        for (var control : List.of(analyze.getParent(), sourceLabel.getParent())) {
            ((GridData) control.getLayoutData()).exclude = !visible;
            control.setVisible(visible);
        }
        tabs.getParent().layout(true, true);
    }

    long beginAnalysis(EditorSnapshot snapshot) {
        if (job != null) {
            job.cancel();
        }
        if (source != null) {
            source.document().removeDocumentListener(edits);
        }
        source = snapshot;
        source.document().addDocumentListener(edits);
        sourceLink.setText("");
        sourceLink.setEnabled(false);
        sourceLabel.setText(snapshot.editor().getEditorInput().getName() + " · "
                + snapshot.context().getDataSource().getContainer().getName());
        advice = null;
        graph.clear();
        findings.removeAll();
        results.setMaximizedControl(details);
        details.setText("Читаем метаданные PostgreSQL и строим логический план…");
        scope.setText("");
        comparison.setInput(null);
        showFirstStep(false);
        changeSummary.setText("Выполняется анализ…");
        recommendationsTab.setText("Рекомендации");
        tabs.setSelection(0);
        showAnalysisHeader(true);
        planVersion.select(0);
        planVersion.setEnabled(false);
        preview.setEnabled(false);
        showInPlan.setEnabled(false);
        apply.setEnabled(false);
        analyze.setEnabled(false);
        cancel.setEnabled(true);
        setStatus("Анализируем запрос…");
        return ++generation;
    }

    void setAnalysisJob(Job job) {
        this.job = job;
    }

    void complete(long request, Analyzer.Result result) {
        if (status.isDisposed() || request != generation) {
            return;
        }
        advice = result;
        var match = result.sourceMatch();
        if (match != null) {
            sourceLink.setText("<a>DISTINCT · стр. " + match.line() + ", ст. " + match.column() + "</a>");
            sourceLink.setToolTipText("Показать в редакторе. " + switch (match.context()) {
                case "membership" -> "Вложенный запрос IN или NOT IN.";
                case "quantified" -> "Сравнение с ANY или ALL.";
                case "exists" -> "Вложенный запрос EXISTS.";
                case "group" -> "В результате есть все поля группировки.";
                case "set" -> "Ветвь операции над множествами.";
                default -> "Проекция запроса.";
            } + " Узел плана №" + match.nodeId() + ".");
            sourceLink.setEnabled(source.isCurrent());
            sourceLink.getParent().layout(true, true);
        }
        showFirstStep(result.firstStep() != null);
        renderComparison();
        for (Analyzer.RuleResult rule : result.rules()) {
            if (rule.status() == Analyzer.Status.FOUND) {
                addFinding(rule);
            }
        }
        for (var property : result.properties()) {
            if (property.status() == PropertyAnalysis.Status.PROVED
                    && result.rules().stream().noneMatch(rule -> alreadyShown(rule, property))) {
                addFinding(propertyFinding(property));
            }
        }
        int count = findings.getItemCount();
        long unsupported = result.rules().stream().filter(rule -> rule.status() == Analyzer.Status.UNSUPPORTED).count();
        scope.setText(unsupported > 0 ? "<a>Ограничения проверки (" + unsupported + ")</a>" : "");
        recommendationsTab.setText("Рекомендации (" + count + ")");
        if (count > 0) {
            results.setMaximizedControl(null);
            findings.setSelection(0);
            showFinding();
        } else {
            details.setText(result.rules().stream().filter(rule -> rule.ruleId().equals("partial-predicate"))
                    .map(Analyzer.RuleResult::explanation).findFirst().orElse(
                            "В поддержанных конструкциях антипаттерны не обнаружены."
                            + (unsupported > 0 ? "\n\nЧасть правил неприменима к этому запросу. Откройте ограничения проверки." : "")));
            renderPlan();
        }
        setStatus(source.isCurrent() ? (count > 0 ? "Найдено рекомендаций — " + count : "Проверка завершена")
                : "Запрос или подключение изменились. Повторите анализ.");
        analyze.setEnabled(true);
        cancel.setEnabled(false);
        apply.setEnabled(source.isCurrent() && result.optimized().changed());
        preview.setEnabled(result.optimized().changed());
        planVersion.setEnabled(result.optimized().changed());
    }

    private void showFirstStep(boolean available) {
        firstStep.setSelection(false);
        firstStep.setVisible(available);
        ((GridData) firstStep.getLayoutData()).exclude = !available;
        firstStep.getParent().layout(true, true);
    }

    private Analyzer.Optimization selectedEdit() {
        return firstStep.getSelection() ? advice.firstStep() : advice.optimized();
    }

    private void renderComparison() {
        var edit = selectedEdit();
        comparison.setInput(new DiffNode(new SqlText("Исходный SQL", source.sql()),
                new SqlText("Исправленный SQL", edit.changed() ? source.replacement(edit.sql()) : source.sql())));
        changeSummary.setText(!edit.changed() ? "Автоматическое исправление отсутствует."
                : advice.firstStep() == null ? "Все исправления." : "");
    }

    private void addFinding(Analyzer.RuleResult rule) {
        var item = new TableItem(findings, SWT.NONE);
        String prefix = switch (rule.category()) {
            case RISK -> "Риск · ";
            case COST -> "Стоимость · ";
            case EDIT -> "Правка · ";
            case FINDING -> "";
        };
        item.setText(prefix + rule.title());
        item.setData(rule);
    }

    private static boolean alreadyShown(Analyzer.RuleResult rule, PropertyAnalysis.Result property) {
        if (rule.status() != Analyzer.Status.FOUND || !rule.matchedNodeIds().contains(property.nodeId())) {
            return false;
        }
        return switch (property.kind()) {
            case "distinct" -> List.of("redundant-distinct", "key-dedup", "context-dedup").contains(rule.ruleId());
            case "empty" -> rule.ruleId().equals("false-filter");
            case "outer_inner" -> rule.ruleId().equals("left-join-filter");
            case "union" -> rule.ruleId().equals("context-merge") || rule.ruleId().equals("context-dedup");
            default -> false;
        };
    }

    private static Analyzer.RuleResult propertyFinding(PropertyAnalysis.Result property) {
        String title;
        String reason;
        String suggestion;
        switch (property.kind()) {
            case "distinct" -> {
                title = "DISTINCT / GROUP BY";
                reason = "Входные строки уже уникальны по этим полям.";
                suggestion = "Можно убрать устранение повторов.";
            }
            case "empty" -> {
                title = "Пустой результат фильтра";
                reason = "Ни одна допустимая входная строка не удовлетворяет условию.";
                suggestion = "Проверьте, должно ли условие отбрасывать все строки.";
            }
            case "join_remove" -> {
                title = "Лишнее внешнее соединение";
                reason = "В данном контексте удаление неиспользуемой стороны сохраняет значения и число повторов.";
                suggestion = "Можно оставить только используемую сторону соединения.";
            }
            case "outer_inner" -> {
                title = "Внешний JOIN можно заменить на INNER";
                reason = "Строки без совпадения отбрасываются последующими операциями.";
                suggestion = "Используйте INNER JOIN, сохранив условия отбора.";
            }
            case "union" -> {
                title = "UNION можно заменить на UNION ALL";
                reason = "Внутри ветвей нет повторов, а их результаты не пересекаются.";
                suggestion = "Используйте UNION ALL.";
            }
            default -> throw new IllegalArgumentException("Неизвестный вид проверки " + property.kind());
        }
        return new Analyzer.RuleResult("property-" + property.kind(), title, "", Analyzer.Status.FOUND,
                reason, suggestion, List.of(property.nodeId()));
    }

    void failed(long request, Exception exception) {
        if (status.isDisposed() || request != generation) {
            return;
        }
        analyze.setEnabled(true);
        cancel.setEnabled(false);
        setStatus("Не удалось проверить запрос.");
        details.setText(exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage());
        scope.setText("<a>Открыть проверку синтаксиса</a>");
        tabs.setSelection(0);
        showAnalysisHeader(true);
        apply.setEnabled(false);
        changeSummary.setText("Исправление недоступно. Проверьте сообщение на вкладке рекомендаций.");
    }

    void cancelled(long request) {
        if (!status.isDisposed() && request == generation) {
            analyze.setEnabled(true);
            cancel.setEnabled(false);
            apply.setEnabled(false);
            details.setText("Можно изменить запрос и запустить анализ снова.");
            changeSummary.setText("Анализ отменён.");
            setStatus("Анализ отменён.");
        }
    }

    private void setStatus(String text) {
        status.setText(text);
        tabs.getParent().layout(true, true);
    }

    private void renderPlan() {
        if (advice == null) {
            return;
        }
        List<Integer> matches = List.of();
        var edit = selectedEdit();
        if (planVersion.getSelectionIndex() == 1) {
            matches = edit.rules().stream().filter(rule -> rule.status() == Analyzer.Status.FOUND)
                    .flatMap(rule -> rule.matchedNodeIds().stream()).toList();
        } else if (findings.getSelectionCount() > 0) {
            matches = ((Analyzer.RuleResult) findings.getSelection()[0].getData()).matchedNodeIds();
        }
        var properties = planVersion.getSelectionIndex() == 1 ? edit.properties() : advice.properties();
        graph.show(planVersion.getSelectionIndex() == 1 ? edit.tree() : advice.tree(), matches,
                properties.stream().filter(property -> property.status() == PropertyAnalysis.Status.PROVED)
                        .map(PropertyAnalysis.Result::nodeId).toList());
    }

    private void showFinding() {
        if (findings.getSelectionCount() == 0) {
            return;
        }
        var rule = (Analyzer.RuleResult) findings.getSelection()[0].getData();
        String evidence = advice.properties().stream()
                .filter(p -> p.status() == PropertyAnalysis.Status.PROVED && rule.matchedNodeIds().contains(p.nodeId()))
                .map(PropertyAnalysis.Result::reason).filter(text -> !text.isBlank()).distinct().collect(Collectors.joining("\n"));
        details.setText(rule.recommendation() + "\n\n" + rule.explanation()
                + (evidence.isEmpty() ? "" : "\n\n" + evidence)
                + (rule.alternativeSql() == null ? "" : "\n\nДля сравнения планов вручную\n" + rule.alternativeSql()));
        showInPlan.setEnabled(true);
        renderPlan();
    }

    private record SqlText(String name, String text) implements ITypedElement, IEncodedStreamContentAccessor {
        public String getName() { return name; }
        public String getType() { return TEXT_TYPE; }
        public Image getImage() { return null; }
        public String getCharset() { return StandardCharsets.UTF_8.name(); }
        public InputStream getContents() { return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)); }
    }

    @Override
    public void setFocus() {
        if (tabs.getSelectionIndex() == tabs.indexOf(syntaxTab)) {
            syntax.setFocus();
        } else {
            analyze.setFocus();
        }
    }

    @Override
    public void dispose() {
        generation++;
        if (job != null) {
            job.cancel();
        }
        if (source != null) {
            source.document().removeDocumentListener(edits);
        }
        super.dispose();
    }
}
