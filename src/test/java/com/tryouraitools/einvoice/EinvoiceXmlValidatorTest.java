package com.tryouraitools.einvoice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class EinvoiceXmlValidatorTest {

    @Test
    void validatesGermanIbanMod97Checksums() {
        assertTrue(EinvoiceXmlValidator.isValidIbanMod97("DE89 3704 0044 0532 0130 00"));
        assertFalse(EinvoiceXmlValidator.isValidIbanMod97("DE00 3704 0044 0532 0130 00"));
        assertFalse(EinvoiceXmlValidator.isValidIbanMod97("INVALID"));
    }

    @Test
    void passesValidXRechnung30InvoiceWithZeroFindings() {
        String validXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <Invoice>
                  <cbc:CustomizationID>urn:cen.eu:en16931:2017#compliant#urn:xeinkauf.de:kosit:xrechnung_3.0</cbc:CustomizationID>
                  <cbc:ID>RE-2027-1042</cbc:ID>
                  <cbc:IssueDate>2027-01-04</cbc:IssueDate>
                  <cbc:DocumentCurrencyCode>EUR</cbc:DocumentCurrencyCode>
                  <cbc:BuyerReference>991-12345-67</cbc:BuyerReference>
                  <cac:AccountingSupplierParty><cac:Party>
                    <cac:PartyTaxScheme><cbc:CompanyID>DE298765432</cbc:CompanyID><cac:TaxScheme><cbc:ID>VAT</cbc:ID></cac:TaxScheme></cac:PartyTaxScheme>
                    <cac:Contact><cbc:Telephone>+49 30 1234567</cbc:Telephone></cac:Contact>
                  </cac:Party></cac:AccountingSupplierParty>
                  <cac:PayeeFinancialAccount><cbc:ID>DE89370400440532013000</cbc:ID></cac:PayeeFinancialAccount>
                  <cac:LegalMonetaryTotal>
                    <cbc:TaxExclusiveAmount>130.00</cbc:TaxExclusiveAmount>
                    <cbc:TaxAmount>22.30</cbc:TaxAmount>
                    <cbc:TaxInclusiveAmount>152.30</cbc:TaxInclusiveAmount>
                  </cac:LegalMonetaryTotal>
                </Invoice>
                """;
        EinvoiceXmlValidator.ValidationResult res = EinvoiceXmlValidator.validateXmlContent("valid.xml", validXml);
        assertEquals(0, res.findings.size());
    }

    @Test
    void catchesBrDe15BrDe6BrCo09IbanAndTaxMathViolations() {
        String brokenXml = """
                <Invoice>
                  <cbc:CustomizationID>urn:cen.eu:en16931:2017#compliant#urn:xeinkauf.de:kosit:xrechnung_3.0</cbc:CustomizationID>
                  <cbc:ID>RE-ERR-1</cbc:ID>
                  <cbc:IssueDate>2027-01-04</cbc:IssueDate>
                  <cbc:DocumentCurrencyCode>EUR</cbc:DocumentCurrencyCode>
                  <cac:PartyTaxScheme><cbc:CompanyID>12/345/67890</cbc:CompanyID><cac:TaxScheme><cbc:ID>VAT</cbc:ID></cac:TaxScheme></cac:PartyTaxScheme>
                  <cac:PayeeFinancialAccount><cbc:ID>DE00370400440532013000</cbc:ID></cac:PayeeFinancialAccount>
                  <cac:LegalMonetaryTotal>
                    <cbc:TaxExclusiveAmount>100.00</cbc:TaxExclusiveAmount>
                    <cbc:TaxAmount>19.00</cbc:TaxAmount>
                    <cbc:TaxInclusiveAmount>150.00</cbc:TaxInclusiveAmount>
                  </cac:LegalMonetaryTotal>
                </Invoice>
                """;
        EinvoiceXmlValidator.ValidationResult res = EinvoiceXmlValidator.validateXmlContent("broken.xml", brokenXml);
        Set<String> codes = res.findings.stream().map(f -> f.code).collect(Collectors.toSet());
        assertTrue(codes.contains("BR_DE_15_MISSING_LEITWEG_ID"));
        assertTrue(codes.contains("BR_DE_6_MISSING_SELLER_PHONE"));
        assertTrue(codes.contains("BR_CO_09_STEUERNUMMER_IN_VAT"));
        assertTrue(codes.contains("ISO_13616_INVALID_IBAN_MOD97"));
        assertTrue(codes.contains("BR_CO_15_TAX_SUM_MISMATCH"));
    }

    @Test
    void scansWorkspaceAndBuildsSarifAndMarkdownWithoutTrackACrossLinks(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("bad-invoice.xml"),
                "<Invoice><cbc:CustomizationID>xrechnung_3.0</cbc:CustomizationID></Invoice>",
                StandardCharsets.UTF_8);
        EinvoiceXmlValidator.ValidationResult res = EinvoiceXmlValidator.scanWorkspace(tempDir);
        assertEquals(1, res.scannedFiles.size());
        assertTrue(res.criticalCount >= 2);

        String sarif = EinvoiceXmlValidator.buildSarifJson(res);
        assertTrue(sarif.contains("\"version\": \"2.1.0\""));
        String md = EinvoiceXmlValidator.buildMarkdownReport(res);
        assertTrue(md.contains("prod_34dKCEf27Tx4xWTisGufUx"));
        assertTrue(md.contains("prod_1CENIyBiLdpYRZkObnGTce"));
        assertFalse(md.contains("prod_7O6FEwgIIW0GwdAYcWuif2"));
        assertFalse(md.toLowerCase().contains("useaitools" + ".me"));
        assertEquals("ch_live_987654321", EinvoiceApiClient.extractCheckoutId("https://einvoice-api.tryouraitools.com/claim?checkout_id=ch_live_987654321"));
    }
}
