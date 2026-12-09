// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo <jrpcone@gmail.com> - https://github.com/jorodriguezpr - https://microrepair.net
// SPDX-License-Identifier: Apache-2.0
package com.jose.hippa.x12;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Reader, writer and acknowledgments; the written X12 is re-read with StAEDI. */
class X12CoreTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 10, 30);

    /** A valid 270 with synthetic data. */
    static final String SAMPLE_270 = "ISA*00*          *00*          *ZZ*SUBMITTER      *ZZ*RECEIVER       *260101*1200*^*00501*000000101*0*T*:~"
            + "GS*HS*SUBMITTER*RECEIVER*20260101*1200*101*X*005010X279A1~"
            + "ST*270*0001*005010X279A1~"
            + "BHT*0022*13*REF0001*20260101*1200~"
            + "HL*1**20*1~NM1*PR*2*SAMPLE PAYER*****PI*990000001~"
            + "HL*2*1*21*1~NM1*1P*2*SAMPLE CLINIC*****XX*1234567893~"
            + "HL*3*2*22*0~TRN*1*TRACE-1*9876543210~NM1*IL*1*DOE*JANE****MI*M0001~REF*EJ*PCN1~DMG*D8*19800101*F~DTP*291*D8*20260101~EQ*30^AI~"
            + "SE*14*0001~GE*1*101~IEA*1*000000101~";

    @Test
    void fhirTextBecomesBasicCharacterSet() {
        assertEquals("MUNOZ ORTIZ", X12Text.basic("  Muñoz   Ortíz "));
        assertEquals("100 CALLE EJEMPLO", X12Text.basic("100 Calle Ejemplo"));
        assertEquals(null, X12Text.basic(null));
    }

    @Test
    void readsEnvelopeAndSegments() throws Exception {
        X12Interchange ic = X12Reader.read(SAMPLE_270);
        assertTrue(ic.issues().isEmpty(), ic.issues().toString());
        assertEquals('*', ic.delimiters().element());
        assertEquals(':', ic.delimiters().component());
        assertEquals('~', ic.delimiters().segment());
        assertEquals("SUBMITTER", ic.senderId());
        X12Interchange.Transaction tx = ic.groups().get(0).transactions().get(0);
        assertTrue(tx.issues().isEmpty());
        assertEquals("270", tx.code());
        assertEquals(12, tx.segments().size());
        X12Segment nm1 = tx.segments().stream().filter(s -> s.is("NM1", "IL")).findFirst().orElseThrow();
        assertEquals("M0001", nm1.element(9));
        assertEquals(9, nm1.position());
        List<HlNode> hl = HlNode.build(tx.segments());
        assertEquals(3, hl.size());
        assertEquals("22", hl.get(2).levelCode());
        assertEquals(hl.get(1), hl.get(2).parent());
        assertTrue(StaediCheck.errors(SAMPLE_270).isEmpty());
    }

    @Test
    void detectsWrongSegmentCountAndControlNumbers() {
        X12Interchange ic = X12Reader.read(SAMPLE_270.replace("SE*14*0001", "SE*15*0001"));
        assertEquals("4", ic.groups().get(0).transactions().get(0).issues().get(0).code());
        assertTrue(Acknowledgments.needs999(ic));

        X12Interchange badIea = X12Reader.read(SAMPLE_270.replace("IEA*1*000000101", "IEA*1*000000102"));
        assertTrue(badIea.hasInterchangeErrors());

        X12Interchange badGe = X12Reader.read(SAMPLE_270.replace("GE*1*101", "GE*1*999"));
        assertEquals("4", badGe.groups().get(0).issues().get(0).code());

        assertThrows(X12SyntaxException.class, () -> X12Reader.read("NOT X12"));
    }

    @Test
    void acceptsOtherDelimitersAndLineBreaks() {
        String alt = SAMPLE_270.replace('*', '|').replace("~", "\n").replace("|:\n", "|>\n");
        X12Interchange ic = X12Reader.read(alt.replace("ISA|00", "ISA|00"));
        assertEquals('|', ic.delimiters().element());
        assertEquals('\n', ic.delimiters().segment());
        assertTrue(ic.issues().isEmpty());
        assertEquals("M0001", ic.groups().get(0).transactions().get(0).segments().get(7).element(9));
    }

    @Test
    void writerProducesValidEnvelopesAndCleansData() throws Exception {
        X12Writer w = new X12Writer(X12Delimiters.STANDARD);
        w.interchange("ZZ", "PAYER", "ZZ", "PROVIDER", "000000007", "T", NOW);
        w.group("HB", "PAYER", "PROVIDER", "7", "005010X279A1", NOW);
        w.transaction("271", "0001", "005010X279A1");
        w.segment("BHT", "0022", "11", "REF*WITH~DELIMS", "20261208", "1030");
        w.segment("HL", "1", null, "20", "1");
        w.segment("NM1", "PR", "2", "SAMPLE PAYER", null, null, null, null, "PI", "990000001");
        w.segment("SVC", w.composite("HC", "90806", "AH"), "40", "30", null, null, null, "1");
        w.endTransaction();
        w.endGroup();
        String x12 = w.endInterchange();

        String isa = x12.substring(0, x12.indexOf('~') + 1);
        assertEquals(106, isa.length(), isa);
        assertTrue(isa.contains("*261208*1030*^*00501*000000007*0*T*:~"));
        assertTrue(x12.contains("BHT*0022*11*REF WITH DELIMS*20261208*1030~"), x12);
        assertTrue(x12.contains("NM1*PR*2*SAMPLE PAYER*****PI*990000001~"));
        assertTrue(x12.contains("SVC*HC:90806:AH*40*30****1~"));
        assertTrue(x12.contains("SE*6*0001~GE*1*7~IEA*1*000000007~"), x12);
        assertTrue(StaediCheck.errors(x12).isEmpty(), StaediCheck.errors(x12).toString());
        assertThrows(IllegalArgumentException.class,
                () -> new X12Writer(X12Delimiters.STANDARD).interchange("ZZ", "A", "ZZ", "B", "12", "T", NOW));
    }

    @Test
    void ack999ForASegmentCountError() throws Exception {
        X12Interchange ic = X12Reader.read(SAMPLE_270.replace("SE*14*0001", "SE*13*0001"));
        String ack = Acknowledgments.build999(ic, "000000555", NOW);
        assertTrue(ack.contains("GS*FA*RECEIVER*SUBMITTER*"), ack);
        assertTrue(ack.contains("ST*999*0001*005010X231A1~AK1*HS*101*005010X279A1~AK2*270*0001*005010X279A1~IK5*R*4~AK9*R*1*1*0~"), ack);
        assertTrue(ack.startsWith("ISA*00*          *00*          *ZZ*RECEIVER       *ZZ*SUBMITTER      *"));
        assertTrue(StaediCheck.errors(ack).isEmpty(), StaediCheck.errors(ack).toString());
    }

    @Test
    void ack999ReportsSegmentErrors() throws Exception {
        X12Interchange ic = X12Reader.read(SAMPLE_270);
        X12Interchange.Transaction tx = ic.groups().get(0).transactions().get(0);
        tx.issues().add(X12Issue.segment("NM1", 4, "2100A", "3", "missing"));
        tx.issues().add(X12Issue.element("DMG", 11, "2100C", 2, "8", "bad date"));
        String ack = Acknowledgments.build999(ic, "000000556", NOW);
        assertTrue(ack.contains("IK3*NM1*4*2100A*3~IK3*DMG*11*2100C*8~IK4*2**8~IK5*R*5~AK9*R*1*1*0~"), ack);
        assertTrue(StaediCheck.errors(ack).isEmpty());
    }

    @Test
    void ta1ForInterchangeErrors() throws Exception {
        X12Interchange ic = X12Reader.read(SAMPLE_270.replace("IEA*1*000000101", "IEA*1*000000102"));
        String ta1 = Acknowledgments.buildTa1(ic, "000000557", NOW);
        assertTrue(ta1.contains("~TA1*000000101*260101*1200*R*001~IEA*0*000000557~"), ta1);
        assertFalse(ta1.contains("GS*"));
    }

    @Test
    void datesAndRanges() {
        assertEquals(null, X12Dates.parse("20260230"));
        X12Dates.Range r = X12Dates.parse("RD8", "20260101-20260110");
        assertTrue(r.overlaps(java.time.LocalDate.of(2026, 1, 5), null));
        assertFalse(r.overlaps(java.time.LocalDate.of(2026, 2, 1), java.time.LocalDate.of(2026, 2, 3)));
        assertEquals("RD8", X12Dates.dtp(r.start(), r.end())[0]);
        assertEquals("D8", X12Dates.dtp(r.start(), r.start())[0]);
    }
}
