package io.github.vaneshik.sqlantipatterns.dbeaver;

import io.github.vaneshik.sqlantipatterns.DialectAnalysis;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbenchPage;
import org.jkiss.dbeaver.ui.editors.sql.SQLEditor;

final class SyntaxPane extends Composite {
    private static final String DEFAULT_DIALECT = "postgres";
    private static final String INSTRUCTIONS = "Выделите SQL или поставьте курсор в запрос, выберите диалект и запустите проверку.";
    private final IWorkbenchPage page;
    private final Combo dialect;
    private final Button check;
    private final Button cancel;
    private final Label source;
    private final StyledText output;
    private Job catalog;
    private boolean catalogLoaded;
    private Job inspection;
    private long generation;
    private EditorSnapshot.Text snapshot;
    private final IDocumentListener edits = new IDocumentListener() {
        @Override
        public void documentAboutToBeChanged(DocumentEvent event) { }

        @Override
        public void documentChanged(DocumentEvent event) {
            getDisplay().asyncExec(() -> {
                if (!isDisposed() && snapshot != null && snapshot.document() == event.getDocument() && !snapshot.isCurrent()) {
                    reset("Текст изменился. Повторите проверку синтаксиса.");
                }
            });
        }
    };

    SyntaxPane(Composite parent, IWorkbenchPage page) {
        super(parent, SWT.NONE);
        this.page = page;
        setLayout(new GridLayout(1, false));
        var actions = new Composite(this, SWT.NONE);
        actions.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        actions.setLayout(new GridLayout(4, false));
        var label = new Label(actions, SWT.NONE);
        label.setText("&Диалект");
        dialect = new Combo(actions, SWT.READ_ONLY);
        dialect.setItems(DEFAULT_DIALECT);
        dialect.select(0);
        dialect.addListener(SWT.Selection, event -> reset("Диалект изменился. Запустите проверку синтаксиса."));
        check = new Button(actions, SWT.PUSH);
        check.setText("Проверить синтаксис");
        check.setToolTipText("Проверяет SQL без подключения и показывает результат в этой вкладке.");
        check.addListener(SWT.Selection, event -> inspect());
        cancel = new Button(actions, SWT.PUSH);
        cancel.setText("Отменить проверку");
        cancel.setEnabled(false);
        cancel.addListener(SWT.Selection, event -> reset("Проверка синтаксиса отменена."));
        source = new Label(this, SWT.WRAP);
        source.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        source.setText("Проверка синтаксиса работает без подключения к базе.");
        output = new StyledText(this, SWT.BORDER | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
        output.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        output.setText(INSTRUCTIONS);
        addDisposeListener(event -> {
            stopInspection();
            if (catalog != null) {
                catalog.cancel();
            }
        });
    }

    @Override
    public boolean setFocus() {
        return (check.isEnabled() ? check : cancel).setFocus();
    }

    void loadDialects() {
        if (catalogLoaded || catalog != null) {
            return;
        }
        catalog = background("Загрузка диалектов SQL", DialectAnalysis::dialects, names -> {
            catalog = null;
            catalogLoaded = true;
            String selected = dialect.getText();
            dialect.setItems(names.toArray(String[]::new));
            int index = dialect.indexOf(selected);
            dialect.select(index >= 0 ? index : dialect.indexOf(DEFAULT_DIALECT));
            layout(true, true);
        }, error -> {
            catalog = null;
            if (output.getText().equals(INSTRUCTIONS)) {
                output.setText("Не удалось загрузить список диалектов. Доступна проверка PostgreSQL.\n\n" + error);
            }
        });
    }

    void inspect() {
        reset("Читаем SQL из редактора…");
        loadDialects();
        if (!(page.getActiveEditor() instanceof SQLEditor editor)) {
            reset("Откройте SQL-редактор и выделите запрос или поставьте в него курсор.");
            return;
        }
        EditorSnapshot.Text text;
        try {
            text = EditorSnapshot.captureText(editor);
            if (text.sql().isBlank()) {
                reset("Выделенный SQL пуст.");
                return;
            }
            int line = text.document().getLineOfOffset(text.offset()) + 1;
            source.setText(editor.getEditorInput().getName() + " · строка " + line + " · " + dialect.getText());
            layout(true, true);
        } catch (Exception exception) {
            reset(message(exception));
            return;
        }
        snapshot = text;
        text.document().addDocumentListener(edits);
        long request = generation;
        String selected = dialect.getText();
        check.setEnabled(false);
        cancel.setEnabled(true);
        output.setText("Проверяем синтаксис…");
        inspection = background("Проверка синтаксиса SQL", () -> DialectAnalysis.inspect(text.sql(), selected),
                report -> complete(request, () -> render(report)),
                error -> complete(request, () -> output.setText("Не удалось выполнить проверку синтаксиса.\n\n" + error)));
    }

    private void complete(long request, Runnable apply) {
        if (request != generation) {
            return;
        }
        if (!snapshot.isCurrent() || page.getActiveEditor() != snapshot.editor()) {
            reset("Запрос или активный редактор изменились. Повторите проверку синтаксиса.");
            return;
        }
        inspection = null;
        check.setEnabled(true);
        cancel.setEnabled(false);
        apply.run();
    }

    private void render(DialectAnalysis.Report report) {
        var text = new StringBuilder(report.error().isEmpty() ? "Синтаксис разобран." : "Ошибка разбора SQL.\n" + report.error());
        if (!report.findings().isEmpty()) {
            text.append("\n\nОсобенности запроса\n").append(String.join("\n", report.findings()));
        }
        int keywordStart = -1;
        if (!report.keywords().isEmpty()) {
            text.append("\n\nКлючевые слова, типы и операторы\n");
            keywordStart = text.length();
            text.append(String.join(", ", report.keywords()));
        }
        output.setText(text.toString());
        if (keywordStart >= 0) {
            output.setStyleRange(new StyleRange(keywordStart, text.length() - keywordStart, null, null, SWT.BOLD));
        }
    }

    private void reset(String message) {
        stopInspection();
        check.setEnabled(true);
        cancel.setEnabled(false);
        source.setText("");
        output.setText(message);
        layout(true, true);
    }

    private void stopInspection() {
        generation++;
        if (inspection != null) {
            inspection.cancel();
            inspection = null;
        }
        if (snapshot != null) {
            snapshot.document().removeDocumentListener(edits);
            snapshot = null;
        }
    }

    private <T> Job background(String name, Supplier<T> action, Consumer<T> success, Consumer<String> failure) {
        var display = getDisplay();
        Job job = Job.create(name, monitor -> {
            Runnable callback;
            try {
                T result = action.get();
                callback = () -> success.accept(result);
            } catch (RuntimeException exception) {
                callback = () -> failure.accept(message(exception));
            }
            var completed = callback;
            if (!display.isDisposed() && !monitor.isCanceled()) {
                display.asyncExec(() -> {
                    if (!isDisposed() && !monitor.isCanceled()) {
                        completed.run();
                    }
                });
            }
            return monitor.isCanceled() ? Status.CANCEL_STATUS : Status.OK_STATUS;
        });
        job.setSystem(true);
        job.schedule();
        return job;
    }

    private static String message(Exception exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }
}
