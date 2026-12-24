package com.web.sms.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.web.sms.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
public class PaymentReceiptPdfService {
    private static final Color INK = new Color(21, 32, 52);
    private static final Color MUTED = new Color(63, 78, 100);
    private static final Color RULE = new Color(148, 163, 184);
    private static final Color PANEL = new Color(240, 244, 249);
    private static final String COLLEGE = "Lakireddy Bali Reddy College of Engineering (Autonomous)";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final Font BODY = FontFactory.getFont(FontFactory.HELVETICA, 10, INK);
    private static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, INK);
    private static final Font SMALL = FontFactory.getFont(FontFactory.HELVETICA, 8, MUTED);
    private static final String[] UNITS = {"zero", "one", "two", "three", "four", "five", "six", "seven",
            "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
            "seventeen", "eighteen", "nineteen"};
    private static final String[] TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty",
            "seventy", "eighty", "ninety"};
    private static final long[] SCALES = {10_000_000, 100_000, 1_000, 100};
    private static final String[] SCALE_NAMES = {"crore", "lakh", "thousand", "hundred"};

    private final JdbcTemplate jdbc;
    private final String address;
    private final byte[] logo;

    public PaymentReceiptPdfService(JdbcTemplate jdbc, @Value("${btms.college.address}") String address) {
        this.jdbc = jdbc;
        this.address = address.startsWith(COLLEGE + ", ") ? address.substring(COLLEGE.length() + 2) : address;
        try (InputStream input = getClass().getResourceAsStream("/logo.jpg")) {
            this.logo = input == null ? null : input.readAllBytes();
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to load the college logo", ex);
        }
    }

    public byte[] download(long studentId, long paymentId) {
        return downloadReceipt(paymentId, studentId);
    }

    public byte[] downloadForAdmin(long paymentId) {
        return downloadReceipt(paymentId, null);
    }

    private byte[] downloadReceipt(long paymentId, Long studentId) {
        String ownershipFilter = studentId == null ? "" : " and p.student_id = ?";
        Object[] parameters = studentId == null ? new Object[]{paymentId} : new Object[]{paymentId, studentId};
        var rows = jdbc.query("""
                select p.id, p.amount, coalesce(p.paid_at, p.created_at) receipt_date,
                       coalesce(nullif(p.transaction_id,''), nullif(p.order_id,'')) payment_reference,
                       p.gateway_name, s.student_id roll_number, s.name student_name, s.parent_name,
                       ay.year_name,
                       coalesce(a.branch_snapshot, d.branch, s.branch) branch,
                       coalesce(a.study_year_snapshot, d.study_year, s.year) study_year,
                       coalesce(a.semester_snapshot, d.semester, s.semester) semester,
                       coalesce(p.receipt_total_fee, f.total_amount, 0) total_fee,
                       coalesce(p.receipt_paid_to_date, f.paid_amount, 0) paid_to_date,
                       (p.receipt_total_fee is not null and p.receipt_paid_to_date is not null) captured_balance
                from payment p
                join fee f on f.id = p.fee_id and f.student_id = p.student_id
                join student s on s.id = p.student_id
                join academic_year ay on ay.id = f.academic_year_id
                left join transport_allocation a on a.id = f.allocation_id
                left join student_academic_details d on d.student_id = s.id and d.academic_year_id = ay.id
                where p.id = ? and p.status = 'SUCCESS' and p.amount > 0
                """ + ownershipFilter, (rs, index) -> new Receipt(rs.getLong("id"), rs.getLong("amount"),
                rs.getObject("receipt_date", LocalDateTime.class), rs.getString("payment_reference"),
                rs.getString("gateway_name"), rs.getString("roll_number"), rs.getString("student_name"),
                rs.getString("parent_name"), rs.getString("year_name"), rs.getString("branch"),
                rs.getString("study_year"), rs.getString("semester"), rs.getLong("total_fee"),
                rs.getLong("paid_to_date"), rs.getBoolean("captured_balance")), parameters);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Payment receipt not found");
        return render(rows.getFirst());
    }

    byte[] render(Receipt receipt) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A5.rotate(), 23, 23, 22, 22);
        try {
            PdfWriter.getInstance(document, bytes);
            document.addTitle("Transport Fee Receipt BTMS-" + receipt.id());
            document.open();
            PdfPTable table = new PdfPTable(new float[]{3f, 1f});
            table.setWidthPercentage(100);

            PdfPCell header = new PdfPCell(branding());
            header.setColspan(2);
            header.setBorderColor(RULE);
            header.setPadding(8);
            table.addCell(header);

            add(table, "TRANSPORT FEE RECEIPT", FontFactory.getFont(FontFactory.TIMES_BOLD, 15, INK), 1, PANEL, Element.ALIGN_LEFT, 7);
            add(table, "STUDENT COPY", BOLD, 1, PANEL, Element.ALIGN_RIGHT, 7);
            add(table, "Receipt No.   BTMS-" + receipt.id(), BOLD, 1, null, Element.ALIGN_LEFT, 5);
            add(table, "Date   " + (receipt.date() == null ? "-" : DATE.format(receipt.date())), BOLD, 1, null, Element.ALIGN_RIGHT, 5);
            line(table, "Roll No. " + value(receipt.rollNumber()) + "   |   Student: " + value(receipt.name()));
            line(table, "Parent / Guardian: " + value(receipt.guardian()));
            line(table, "Academic Year: " + value(receipt.academicYear()) + "   |   Branch: " + value(receipt.branch())
                    + "   |   Year / Semester: " + value(receipt.studyYear()) + " / " + value(receipt.semester()));

            add(table, "DESCRIPTION", BOLD, 1, PANEL, Element.ALIGN_LEFT, 6);
            add(table, "AMOUNT (INR)", BOLD, 1, PANEL, Element.ALIGN_RIGHT, 6);
            add(table, "Transport fee", BODY, 1, null, Element.ALIGN_LEFT, 8);
            add(table, money(receipt.amount()), BODY, 1, null, Element.ALIGN_RIGHT, 8);
            add(table, "Total paid for this transaction", BOLD, 1, null, Element.ALIGN_LEFT, 6);
            add(table, money(receipt.amount()), BOLD, 1, null, Element.ALIGN_RIGHT, 6);

            line(table, "In words: Rupees " + words(receipt.amount()) + " only");
            line(table, "Payment Mode: " + paymentMode(receipt.gateway()) + "   |   Reference: " + value(receipt.reference()));
            line(table, (receipt.capturedBalance() ? "Remaining due after payment: INR " : "Current remaining due: INR ")
                    + money(Math.max(0, receipt.totalFee() - receipt.paidToDate())));
            add(table, "System-generated receipt from LBRCE Bus Transportation Management System.", SMALL,
                    2, PANEL, Element.ALIGN_LEFT, 6);
            document.add(table);
            document.close();
            return bytes.toByteArray();
        } catch (IOException | DocumentException ex) {
            throw new IllegalStateException("Unable to generate payment receipt", ex);
        } finally {
            if (document.isOpen()) document.close();
        }
    }

    private PdfPTable branding() throws IOException, DocumentException {
        PdfPTable header = new PdfPTable(new float[]{46f, 464f});
        if (logo != null) {
            Image image = Image.getInstance(logo);
            image.scaleToFit(36, 36);
            PdfPCell crest = new PdfPCell(image, false);
            crest.setVerticalAlignment(Element.ALIGN_MIDDLE);
            crest.setBorder(Rectangle.NO_BORDER);
            header.addCell(crest);
        }
        PdfPCell title = new PdfPCell();
        title.setBorder(Rectangle.NO_BORDER);
        if (logo == null) title.setColspan(2);
        title.addElement(new Paragraph(COLLEGE.toUpperCase(Locale.ROOT),
                FontFactory.getFont(FontFactory.TIMES_BOLD, 11, INK)));
        title.addElement(new Paragraph(address, SMALL));
        header.addCell(title);
        return header;
    }

    private void line(PdfPTable table, String value) {
        add(table, value, BODY, 2, null, Element.ALIGN_LEFT, 5);
    }

    private void add(PdfPTable table, String text, Font font, int columns, Color background, int align, float padding) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setColspan(columns);
        cell.setBorderColor(RULE);
        cell.setBorderWidth(.6f);
        cell.setBackgroundColor(background);
        cell.setHorizontalAlignment(align);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(padding);
        table.addCell(cell);
    }

    private static String value(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private static String paymentMode(String gateway) {
        if ("RAZORPAY".equalsIgnoreCase(gateway)) return "Online (Razorpay)";
        if ("ADMIN_MANUAL".equalsIgnoreCase(gateway)) return "Manual (transport office)";
        return value(gateway);
    }

    private static String money(long amount) {
        String digits = Long.toString(amount);
        if (digits.length() <= 3) return digits + ".00";
        int lastGroup = digits.length() - 3;
        var formatted = new StringBuilder(digits.substring(lastGroup)).insert(0, ',');
        for (int end = lastGroup; end > 0; end -= 2) {
            int start = Math.max(0, end - 2);
            formatted.insert(0, digits.substring(start, end));
            if (start > 0) formatted.insert(0, ',');
        }
        return formatted + ".00";
    }

    private static String words(long amount) {
        for (int i = 0; i < SCALES.length; i++) {
            long scale = SCALES[i];
            if (amount >= scale) {
                long remainder = amount % scale;
                return words(amount / scale) + " " + SCALE_NAMES[i] + (remainder == 0 ? "" : " " + words(remainder));
            }
        }
        if (amount < UNITS.length) return UNITS[(int) amount];
        int units = (int) (amount % 10);
        return TENS[(int) amount / 10] + (units == 0 ? "" : "-" + UNITS[units]);
    }

    record Receipt(long id, long amount, LocalDateTime date, String reference, String gateway, String rollNumber,
                   String name, String guardian, String academicYear, String branch, String studyYear,
                   String semester, long totalFee, long paidToDate, boolean capturedBalance) {}
}
