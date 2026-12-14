package io.github.vaneshik.sqlantipatterns.dbeaver;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextSelection;
import org.jkiss.dbeaver.model.exec.DBCExecutionContext;
import org.jkiss.dbeaver.model.sql.SQLQuery;
import org.jkiss.dbeaver.model.struct.DBSObject;
import org.jkiss.dbeaver.ui.editors.sql.SQLEditor;

record EditorSnapshot(SQLEditor editor, IDocument document, String fullText,
                      int offset, int length, String sql, DBCExecutionContext context,
                      DBSObject catalog, DBSObject schema) {
    static EditorSnapshot capture(SQLEditor editor) throws BadLocationException {
        var text = captureText(editor);
        var context = editor.getExecutionContext();
        if (context == null || !context.isConnected()) {
            throw new IllegalArgumentException("Подключите SQL-редактор к PostgreSQL.");
        }
        return new EditorSnapshot(editor, text.document(), text.fullText(), text.offset(), text.length(),
                text.sql(), context, context.getContextDefaults().getDefaultCatalog(),
                context.getContextDefaults().getDefaultSchema());
    }

    static Text captureText(SQLEditor editor) throws BadLocationException {
        IDocument document = editor.getDocument();
        var selection = editor.getSelectionProvider().getSelection();
        int offset;
        int length;
        if (selection instanceof ITextSelection text && text.getLength() > 0) {
            offset = text.getOffset();
            length = text.getLength();
        } else if (editor.extractActiveQuery() instanceof SQLQuery query) {
            offset = query.getOffset();
            length = query.getLength();
        } else {
            throw new IllegalArgumentException("Поставьте курсор в SQL-запрос или выделите текст запроса.");
        }
        return new Text(editor, document, document.get(), offset, length, document.get(offset, length));
    }

    record Text(SQLEditor editor, IDocument document, String fullText, int offset, int length, String sql) {
        boolean isCurrent() {
            return textIsCurrent(editor, document, fullText);
        }
    }

    private static boolean textIsCurrent(SQLEditor editor, IDocument document, String fullText) {
        return !editor.isDisposed() && editor.getDocument() == document && fullText.equals(document.get());
    }

    boolean isCurrent() {
        return textIsCurrent(editor, document, fullText) && editor.getSite().getPage().getActiveEditor() == editor
                && editor.getExecutionContext() == context
                && context.isConnected() && context.getContextDefaults().getDefaultCatalog() == catalog
                && context.getContextDefaults().getDefaultSchema() == schema;
    }

    void apply(String suggestion) throws BadLocationException {
        if (!editor.isEditable() || !editor.validateEditorInputState()) {
            throw new IllegalStateException("Редактор недоступен для изменения.");
        }
        if (!isCurrent()) {
            throw new IllegalStateException("Текст или подключение изменились. Повторите анализ.");
        }
        String replacement = replacement(suggestion);
        var undo = editor.getTextViewer().getRewriteTarget();
        undo.beginCompoundChange();
        try {
            document.replace(offset, length, replacement);
        } finally {
            undo.endCompoundChange();
        }
        editor.selectAndReveal(offset, replacement.length());
        editor.setFocus();
    }

    String replacement(String suggestion) {
        String replacement = suggestion.stripTrailing();
        if (!sql.stripTrailing().endsWith(";") && replacement.endsWith(";")) {
            replacement = replacement.substring(0, replacement.length() - 1);
        }
        return replacement;
    }
}
