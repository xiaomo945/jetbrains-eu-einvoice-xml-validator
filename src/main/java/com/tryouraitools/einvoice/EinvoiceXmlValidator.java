package com.tryouraitools.einvoice;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class EinvoiceXmlValidator {

    public static final String DE_GUIDE_URL = "https://einvoice-api.tryouraitools.com/de-erechnung-2027/?utm_source=jetbrains&utm_medium=marketplace&utm_campaign=einvoice_jb";
    public static final String WEB_TOOL_URL = "https://tryouraitools.com/tools/peppol-en16931-xml-validator/?utm_source=jetbrains&utm_medium=marketplace&utm_campaign=einvoice_jb";
    public static final String STARTER_PASS_9_URL = "https://www.creem.io/product/prod_34dKCEf27Tx4xWTisGufUx";
    public static final String TEAM_PASS_49_URL = "https://www.creem.io/product/prod_1CENIyBiLdpYRZkObnGTce";
    public static final String MANAGER_EXPENSE_NOTE =
            "Quick compliance request: Ahead of the Jan 1, 2027 German E-Rechnung mandate (Sec. 14 UStG), I am using EU E-Invoice & XRechnung XML Validator inside IntelliJ IDEA to verify EN 16931 / XRechnung 3.0 & KSeF FA(3) XML before release. " +
            "Can I expense the $9 one-time 30d Solo Pass (1,000 live calls, zero auto-renew: " + STARTER_PASS_9_URL + ") or $49 one-time 90d Team Pass (up to 5 devs, 15,000 calls, zero auto-renew, shared across 5 gateways: " + TEAM_PASS_49_URL + ")? " +
            "Instant PDF/VAT receipt via Creem included.";

    private static final Set<String> IGNORED_DIRS = Set.of(
            "node_modules", ".git", ".idea", ".gradle", "build", "dist", "target", "out",
            ".venv", "venv", "coverage", ".einvoice-validator"
    );

    private static final Pattern INVOICE_ROOT = Pattern.compile("<(?:[A-Za-z0-9_-]+:)?(?:Invoice|CreditNote|CrossIndustryInvoice)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern XRECHNUNG_MARKER = Pattern.compile("xrechnung|xeinkauf\\.de", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_ID = Pattern.compile("<(?:cbc|ram):ID>([^<]+)</(?:cbc|ram):ID>");
    private static final Pattern TAG_DATE = Pattern.compile("<(?:cbc:IssueDate|udt:DateTimeString)[^>]*>([^<]+)</(?:cbc:IssueDate|udt:DateTimeString)>");
    private static final Pattern TAG_CURRENCY = Pattern.compile("<(?:cbc:DocumentCurrencyCode|ram:InvoiceCurrencyCode)>([A-Z]{3})</(?:cbc:DocumentCurrencyCode|ram:InvoiceCurrencyCode)>");
    private static final Pattern TAG_BUYER_REF = Pattern.compile("<(?:cbc|ram):BuyerReference>([^<]+)</(?:cbc|ram):BuyerReference>");
    private static final Pattern TAG_TELEPHONE = Pattern.compile("<(?:cbc:Telephone|ram:CompleteNumber)>([^<]+)</(?:cbc:Telephone|ram:CompleteNumber)>");
    private static final Pattern VAT_SCHEME_BLOCK = Pattern.compile("<cac:PartyTaxScheme>([\\s\\S]*?)</cac:PartyTaxScheme>", Pattern.CASE_INSENSITIVE);
    private static final Pattern COMPANY_ID = Pattern.compile("<cbc:CompanyID>([^<]+)</cbc:CompanyID>");
    private static final Pattern SCHEME_VAT = Pattern.compile("<cac:TaxScheme>\\s*<cbc:ID>\\s*VAT\\s*</cbc:ID>", Pattern.CASE_INSENSITIVE);
    private static final Pattern GERMAN_STEUERNR = Pattern.compile("^\\d{2,3}/\\d{3}/\\d{4,5}$");
    private static final Pattern EU_VAT_PREFIX = Pattern.compile("^[A-Z]{2}[A-Z0-9]{2,14}$");
    private static final Pattern PAYEE_IBAN = Pattern.compile("<(?:cac:PayeeFinancialAccount|ram:PayeePartyCreditorFinancialAccount)>[\\s\\S]*?<(?:cbc:ID|ram:IBANID)>([^<]+)</(?:cbc:ID|ram:IBANID)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAX_EXCL = Pattern.compile("<(?:cbc:TaxExclusiveAmount|ram:TaxBasisTotalAmount)[^>]*>\\s*([-+]?\\d+(?:\\.\\d+)?)\\s*</");
    private static final Pattern TAX_AMT = Pattern.compile("<(?:cbc:TaxAmount|ram:TaxTotalAmount)[^>]*>\\s*([-+]?\\d+(?:\\.\\d+)?)\\s*</");
    private static final Pattern TAX_INCL = Pattern.compile("<(?:cbc:TaxInclusiveAmount|ram:GrandTotalAmount)[^>]*>\\s*([-+]?\\d+(?:\\.\\d+)?)\\s*</");

    private EinvoiceXmlValidator() {}

    public static final class Finding {
        public final String code;
        public final String severity;
        public final String rule;
        public final String filePath;
        public final int line;
        public final String detail;

        public Finding(String code, String severity, String rule, String filePath, int line, String detail) {
            this.code = code;
            this.severity = severity;
            this.rule = rule;
            this.filePath = filePath;
            this.line = line;
            this.detail = detail;
        }
    }

    public static final class ValidationResult {
        public final List<String> scannedFiles;
        public final List<Finding> findings;
        public final int criticalCount;
        public final int highCount;
        public final int warnCount;

        public ValidationResult(List<String> scannedFiles, List<Finding> findings) {
            this.scannedFiles = scannedFiles;
            this.findings = findings;
            int c = 0, h = 0, w = 0;
            for (Finding f : findings) {
                if ("CRITICAL".equals(f.severity)) c++;
                else if ("HIGH".equals(f.severity)) h++;
                else w++;
            }
            this.criticalCount = c;
            this.highCount = h;
            this.warnCount = w;
        }
    }

    public static boolean isValidIbanMod97(String rawIban) {
        if (rawIban == null) return false;
        String clean = rawIban.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (clean.length() < 15 || clean.length() > 34 || !clean.matches("^[A-Z]{2}\\d{2}[A-Z0-9]+$")) {
            return false;
        }
        String rearranged = clean.substring(4) + clean.substring(0, 4);
        StringBuilder numeric = new StringBuilder(rearranged.length() * 2);
        for (int i = 0; i < rearranged.length(); i++) {
            char ch = rearranged.charAt(i);
            if (ch >= '0' && ch <= '9') numeric.append(ch);
            else numeric.append(ch - 'A' + 10);
        }
        return new BigInteger(numeric.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        int lim = Math.min(Math.max(0, offset), text.length());
        for (int i = 0; i < lim; i++) {
            if (text.charAt(i) == '\n') line++;
        }
        return line;
    }

    public static boolean looksLikeEinvoiceXml(String text) {
        return text != null && INVOICE_ROOT.matcher(text).find();
    }

    public static ValidationResult validateXmlContent(String filePath, String xml) {
        String norm = filePath == null ? "invoice.xml" : filePath.replace('\\', '/');
        String text = xml == null ? "" : xml;
        List<Finding> findings = new ArrayList<>();

        if (!looksLikeEinvoiceXml(text)) {
            return new ValidationResult(List.of(), findings);
        }

        boolean isXRechnung = XRECHNUNG_MARKER.matcher(text).find();

        if (!TAG_ID.matcher(text).find()) {
            findings.add(new Finding("EN16931_MISSING_ID", "CRITICAL", "BT-1", norm, 1,
                    "Missing invoice identifier (<cbc:ID> or <ram:ID>). Required by EN 16931 BT-1."));
        }
        if (!TAG_DATE.matcher(text).find()) {
            findings.add(new Finding("EN16931_MISSING_ISSUE_DATE", "CRITICAL", "BT-2", norm, 1,
                    "Missing invoice issue date (<cbc:IssueDate> or <udt:DateTimeString>). Required by EN 16931 BT-2."));
        }
        if (!TAG_CURRENCY.matcher(text).find()) {
            findings.add(new Finding("EN16931_MISSING_CURRENCY", "HIGH", "BT-5", norm, 1,
                    "Missing 3-letter ISO 4217 currency code (<cbc:DocumentCurrencyCode> / <ram:InvoiceCurrencyCode>)."));
        }

        if (isXRechnung) {
            if (!TAG_BUYER_REF.matcher(text).find()) {
                findings.add(new Finding("BR_DE_15_MISSING_LEITWEG_ID", "HIGH", "BR-DE-15", norm, 1,
                        "German XRechnung 3.0 requires <cbc:BuyerReference> (Leitweg-ID / BT-10)."));
            }
            if (!TAG_TELEPHONE.matcher(text).find()) {
                findings.add(new Finding("BR_DE_6_MISSING_SELLER_PHONE", "HIGH", "BR-DE-6", norm, 1,
                        "German XRechnung 3.0 requires seller contact phone (<cbc:Telephone> / <ram:CompleteNumber>)."));
            }
        }

        Matcher taxBlock = VAT_SCHEME_BLOCK.matcher(text);
        while (taxBlock.find()) {
            String block = taxBlock.group(1);
            if (SCHEME_VAT.matcher(block).find()) {
                Matcher cid = COMPANY_ID.matcher(block);
                if (cid.find()) {
                    String val = cid.group(1).trim();
                    if (GERMAN_STEUERNR.matcher(val).matches() || !EU_VAT_PREFIX.matcher(val).matches()) {
                        findings.add(new Finding("BR_CO_09_STEUERNUMMER_IN_VAT", "CRITICAL", "BR-CO-09", norm, lineOf(text, taxBlock.start()),
                                "Invalid VAT ID '" + val + "' inside TaxScheme=VAT. German Steuernummer must use TaxScheme=FC; EU VAT requires 2-letter ISO prefix (e.g. DE123456789)."));
                    }
                }
            }
        }

        Matcher ibanM = PAYEE_IBAN.matcher(text);
        while (ibanM.find()) {
            String iban = ibanM.group(1).trim();
            if (!isValidIbanMod97(iban)) {
                findings.add(new Finding("ISO_13616_INVALID_IBAN_MOD97", "CRITICAL", "ISO 13616", norm, lineOf(text, ibanM.start()),
                        "Payee IBAN '" + iban + "' failed ISO 13616 Mod-97 checksum validation."));
            }
        }

        Matcher exclM = TAX_EXCL.matcher(text);
        Matcher taxM = TAX_AMT.matcher(text);
        Matcher inclM = TAX_INCL.matcher(text);
        if (exclM.find() && taxM.find() && inclM.find()) {
            try {
                BigDecimal excl = new BigDecimal(exclM.group(1));
                BigDecimal tax = new BigDecimal(taxM.group(1));
                BigDecimal incl = new BigDecimal(inclM.group(1));
                BigDecimal diff = excl.add(tax).subtract(incl).abs();
                if (diff.compareTo(new BigDecimal("0.01")) > 0) {
                    findings.add(new Finding("BR_CO_15_TAX_SUM_MISMATCH", "CRITICAL", "BR-CO-15", norm, lineOf(text, inclM.start()),
                            "Tax math mismatch: TaxExclusiveAmount (" + excl + ") + TaxAmount (" + tax + ") != TaxInclusiveAmount (" + incl + ")."));
                }
            } catch (NumberFormatException ignored) {
                // Non-numeric handled by schema
            }
        }

        findings.sort(Comparator.comparingInt(f -> f.line));
        return new ValidationResult(List.of(norm), findings);
    }

    public static ValidationResult scanWorkspace(Path rootDir) throws IOException {
        List<String> scanned = new ArrayList<>();
        List<Finding> allFindings = new ArrayList<>();
        if (rootDir == null || !Files.exists(rootDir)) {
            return new ValidationResult(scanned, allFindings);
        }

        Files.walkFileTree(rootDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(rootDir) && IGNORED_DIRS.contains(dir.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (scanned.size() >= 250) return FileVisitResult.TERMINATE;
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".xml") && attrs.size() <= 2_000_000L) {
                    try {
                        String text = Files.readString(file, StandardCharsets.UTF_8);
                        if (looksLikeEinvoiceXml(text)) {
                            String rel = rootDir.relativize(file).toString().replace('\\', '/');
                            ValidationResult r = validateXmlContent(rel, text);
                            scanned.add(rel);
                            allFindings.addAll(r.findings);
                        }
                    } catch (IOException ignored) {
                        // Skip unreadable XML
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });

        return new ValidationResult(scanned, allFindings);
    }

    public static String buildMarkdownReport(ValidationResult res) {
        StringBuilder sb = new StringBuilder();
        sb.append("# EU E-Invoice & XRechnung 3.0 Compliance Audit Report\n\n");
        sb.append("- **XML Invoices Audited**: ").append(res.scannedFiles.size()).append("\n");
        sb.append("- **Findings**: ")
                .append(res.criticalCount).append(" CRITICAL | ")
                .append(res.highCount).append(" HIGH | ")
                .append(res.warnCount).append(" WARN\n\n");
        if (res.findings.isEmpty()) {
            sb.append("All scanned EN 16931 / XRechnung 3.0 XML invoices passed local checks cleanly.\n");
        } else {
            sb.append("## Violations Detected\n\n");
            for (Finding f : res.findings) {
                sb.append("- **[").append(f.severity).append(" / ").append(f.rule).append("]** `")
                        .append(f.filePath).append(":").append(f.line).append("` `")
                        .append(f.code).append("`: ").append(f.detail).append("\n");
            }
        }
        sb.append("\n---\n");
        sb.append("- **Germany 2027 E-Rechnung Guide & Live Sandbox**: ").append(DE_GUIDE_URL).append("\n");
        sb.append("- **30-Day Solo Pass ($9 one-time, 1,000 live calls, zero auto-renew, instant PDF/VAT receipt)**: ").append(STARTER_PASS_9_URL).append("\n");
        sb.append("- **90-Day Team Pass ($49 one-time, up to 5 devs, 15,000 live calls, zero auto-renew)**: ").append(TEAM_PASS_49_URL).append("\n");
        return sb.toString();
    }

    public static String buildSarifJson(ValidationResult res) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"version\": \"2.1.0\",\n");
        sb.append("  \"$schema\": \"https://json.schemastore.org/sarif-2.1.0.json\",\n");
        sb.append("  \"runs\": [{\n    \"tool\": { \"driver\": { \"name\": \"EU E-Invoice & XRechnung XML Validator\", \"informationUri\": \"")
                .append(jsonEscape(DE_GUIDE_URL)).append("\" } },\n");
        sb.append("    \"results\": [\n");
        for (int i = 0; i < res.findings.size(); i++) {
            Finding f = res.findings.get(i);
            String level = "CRITICAL".equals(f.severity) ? "error" : ("HIGH".equals(f.severity) ? "warning" : "note");
            sb.append("      { \"ruleId\": \"").append(jsonEscape(f.code))
                    .append("\", \"level\": \"").append(level)
                    .append("\", \"message\": { \"text\": \"").append(jsonEscape(f.detail))
                    .append("\" }, \"locations\": [{ \"physicalLocation\": { \"artifactLocation\": { \"uri\": \"")
                    .append(jsonEscape(f.filePath)).append("\" }, \"region\": { \"startLine\": ")
                    .append(Math.max(1, f.line)).append(" } } }] }")
                    .append(i + 1 < res.findings.size() ? "," : "").append("\n");
        }
        sb.append("    ]\n  }]\n}\n");
        return sb.toString();
    }

    public static String jsonEscape(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.toString();
    }
}
