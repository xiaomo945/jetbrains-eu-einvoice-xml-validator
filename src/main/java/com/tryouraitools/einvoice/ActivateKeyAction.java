package com.tryouraitools.einvoice;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

public final class ActivateKeyAction extends AnAction implements DumbAware {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        String input = Messages.showInputDialog(
                project,
                "Paste your Creem Checkout ID (ch_...) or Bearer API Key (hei_...) to unlock 1,000+ live EN 16931 checks:",
                "Activate EU E-Invoice Starter Pass",
                Messages.getQuestionIcon()
        );
        if (input == null || input.isBlank()) return;
        String clean = input.trim();

        if (EinvoiceApiClient.extractCheckoutId(clean) != null) {
            ProgressManager.getInstance().run(new Task.Backgroundable(project, "Activating Creem Starter Pass", false) {
                @Override
                public void run(@NotNull ProgressIndicator indicator) {
                    try {
                        EinvoiceApiClient.ClaimResult res = EinvoiceApiClient.claimKey(clean);
                        ApplicationManager.getApplication().invokeLater(() -> {
                            if (res.ok && res.apiKey != null) {
                                EinvoiceKeyStore.saveApiKey(res.apiKey);
                                Messages.showInfoMessage(
                                        project,
                                        "Activated " + res.tier.toUpperCase() + " plan! Key saved securely in JetBrains PasswordSafe.",
                                        "Activation Complete"
                                );
                            } else {
                                Messages.showErrorDialog(project, res.errorMessage, "Activation Failed");
                            }
                        });
                    } catch (Exception ex) {
                        ApplicationManager.getApplication().invokeLater(() ->
                                Messages.showErrorDialog(project, "Activation error: " + ex.getMessage(), "Activation Failed"));
                    }
                }
            });
        } else {
            EinvoiceKeyStore.saveApiKey(clean);
            Messages.showInfoMessage(project, "Bearer API key stored securely in JetBrains PasswordSafe.", "Key Saved");
        }
    }
}
