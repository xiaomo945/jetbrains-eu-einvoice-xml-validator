package com.tryouraitools.einvoice;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.actionSystem.ex.ActionUtil;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBPanel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.NotNull;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class EinvoiceToolWindowFactory implements ToolWindowFactory, DumbAware {

    private static final Map<Project, JTextArea> OUTPUT_BY_PROJECT = new ConcurrentHashMap<>();
    private static final Map<Project, JBLabel> STATUS_BY_PROJECT = new ConcurrentHashMap<>();

    public static void updateResults(Project project, String statusLine, String body) {
        if (project == null) return;
        JBLabel lbl = STATUS_BY_PROJECT.get(project);
        if (lbl != null) lbl.setText(statusLine);
        JTextArea area = OUTPUT_BY_PROJECT.get(project);
        if (area != null) {
            area.setText(body);
            area.setCaretPosition(0);
        }
    }

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        JBPanel<?> root = new JBPanel<>(new BorderLayout(0, 8));
        root.setBorder(JBUI.Borders.empty(10));

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JBLabel title = new JBLabel("EU E-Invoice & XRechnung 3.0 XML Validator (Jan 1, 2027 UStG Ready)");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        top.add(title);
        top.add(Box.createVerticalStrut(4));

        JBLabel status = new JBLabel("Ready. Zero-upload offline UBL 2.1 / CII validator for IntelliJ IDEA & JetBrains IDEs.");
        STATUS_BY_PROJECT.put(project, status);
        top.add(status);
        top.add(Box.createVerticalStrut(8));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        buttons.add(makeActionButton(project, "Scan Project XML (Free)", "com.tryouraitools.einvoice.ScanLocal"));
        buttons.add(makeActionButton(project, "Verify Live (2/day IP)", "com.tryouraitools.einvoice.VerifyLive"));
        buttons.add(makeActionButton(project, "Export SARIF", "com.tryouraitools.einvoice.ExportSarif"));
        buttons.add(makeActionButton(project, "Activate $9 Pass", "com.tryouraitools.einvoice.ActivateKey"));
        buttons.add(makeActionButton(project, "Copy Expense Note", "com.tryouraitools.einvoice.CopyExpenseNote"));

        JButton guideBtn = new JButton("DE 2027 Guide & $9 Pass");
        guideBtn.addActionListener(e -> BrowserUtil.browse(EinvoiceXmlValidator.DE_GUIDE_URL));
        buttons.add(guideBtn);

        top.add(buttons);
        root.add(top, BorderLayout.NORTH);

        JTextArea output = new JTextArea();
        output.setEditable(false);
        output.setLineWrap(true);
        output.setWrapStyleWord(true);
        output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        output.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        output.setText(
                "Zero-upload local EN 16931 / XRechnung 3.0 validator ready.\n\n" +
                "Local checks (unlimited, offline):\n" +
                "  - BT-1 Invoice ID, BT-2 Issue Date, BT-5 Currency\n" +
                "  - BR-DE-15 Leitweg-ID & BR-DE-6 Seller Telephone\n" +
                "  - BR-CO-09 Steuernummer (FC) vs EU VAT ID\n" +
                "  - ISO 13616 Mod-97 IBAN checksum & BR-CO-15 tax math\n\n" +
                "Optional live hosted preflight (2 free calls/day per IP; use synthetic test data only):\n" +
                "  - Calls https://einvoice-api.tryouraitools.com/v1/validate/peppol-en16931 (also supports KSeF FA(3))\n" +
                "  - Need more? $9 one-time 30d Solo Pass (1,000 calls) or $49 one-time 90d Team Pass (15,000 calls, zero auto-renew, shared across 5 gateways)."
        );
        OUTPUT_BY_PROJECT.put(project, output);

        root.add(new JBScrollPane(output), BorderLayout.CENTER);
        Content content = ContentFactory.getInstance().createContent(root, "", false);
        toolWindow.getContentManager().addContent(content);
    }

    private static JButton makeActionButton(Project project, String label, String actionId) {
        JButton btn = new JButton(label);
        btn.addActionListener(e -> {
            AnAction action = ActionManager.getInstance().getAction(actionId);
            if (action != null) {
                DataContext ctx = dataId -> CommonDataKeys.PROJECT.is(dataId) ? project : null;
                ActionUtil.invokeAction(action, ctx, ActionPlaces.TOOLWINDOW_CONTENT, null, null);
            }
        });
        return btn;
    }
}
