package com.tryouraitools.einvoice;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

public final class VerifyLiveAction extends AnAction implements DumbAware {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;
        Editor editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
        if (editor == null) {
            EinvoiceToolWindowFactory.updateResults(project, "Open an XRechnung / EN 16931 XML file in the editor first.", "No active XML editor found.");
            return;
        }
        String xmlText = editor.getDocument().getText();
        if (!EinvoiceXmlValidator.looksLikeEinvoiceXml(xmlText)) {
            EinvoiceToolWindowFactory.updateResults(project, "Active file does not look like UBL/CII e-invoice XML.", "Open an Invoice, CreditNote, or CrossIndustryInvoice XML file.");
            return;
        }

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Verifying XML via einvoice-api.tryouraitools.com", false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    String apiKey = EinvoiceKeyStore.loadApiKey();
                    EinvoiceApiClient.LiveResult live = EinvoiceApiClient.validateLive(xmlText, apiKey);
                    ApplicationManager.getApplication().invokeLater(() -> {
                        if (live.quotaExceeded) {
                            EinvoiceToolWindowFactory.updateResults(
                                    project,
                                    "Free daily limit (3/day) reached. Unlock 1,000 checks for $9 (30d, no auto-renew).",
                                    live.body
                            );
                            int choice = Messages.showDialog(
                                    project,
                                    "Free daily EN 16931 API sandbox quota (3/day) reached.\nUnlock 1,000 live checks for 30 days with the $9 Starter Pass (no auto-renew, instant PDF/VAT receipt via Creem).",
                                    "EU E-Invoice Validator - Upgrade to $9 Starter Pass",
                                    new String[]{"Get $9 Starter Pass", "DE 2027 Guide", "Close"},
                                    0,
                                    Messages.getInformationIcon()
                            );
                            if (choice == 0) BrowserUtil.browse(EinvoiceXmlValidator.STARTER_PASS_9_URL);
                            else if (choice == 1) BrowserUtil.browse(EinvoiceXmlValidator.DE_GUIDE_URL);
                            return;
                        }
                        String rem = live.remainingHeader.isEmpty() ? "" : (" | Remaining: " + live.remainingHeader);
                        EinvoiceToolWindowFactory.updateResults(project, "Live EN 16931 API HTTP " + live.statusCode + rem, live.body);
                    });
                } catch (Exception ex) {
                    ApplicationManager.getApplication().invokeLater(() ->
                            EinvoiceToolWindowFactory.updateResults(project, "Live API error: " + ex.getMessage(), ex.toString()));
                }
            }
        });
    }
}
