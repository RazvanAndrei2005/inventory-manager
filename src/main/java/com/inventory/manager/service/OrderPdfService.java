package com.inventory.manager.service;

import com.inventory.manager.dto.OrderItemResponseDto;
import com.inventory.manager.dto.OrderResponseDto;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Generates PDF invoices and packing slips for orders using OpenPDF.
 */
@Service
public class OrderPdfService {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    public byte[] generateInvoice(OrderResponseDto order) {
        return buildPdf(order, false);
    }

    public byte[] generatePackingSlip(OrderResponseDto order) {
        return buildPdf(order, true);
    }

    private byte[] buildPdf(OrderResponseDto order, boolean packingSlip) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 40, 40, 48, 48);

        try {
            PdfWriter.getInstance(document, out);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, new Color(30, 41, 59));
            Font subtitleFont = FontFactory.getFont(FontFactory.HELVETICA, 10, new Color(100, 116, 139));
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, new Color(51, 65, 85));
            Font valueFont = FontFactory.getFont(FontFactory.HELVETICA, 10, new Color(15, 23, 42));
            Font totalFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, new Color(15, 23, 42));

            Paragraph brand = new Paragraph("Inventory Manager", subtitleFont);
            document.add(brand);

            Paragraph title = new Paragraph(
                    (packingSlip ? "PACKING SLIP" : "INVOICE") + " — Order #" + order.getId(),
                    titleFont
            );
            title.setSpacingAfter(14f);
            document.add(title);

            addMetaLine(document, "Customer: ", order.getUsername(), labelFont, valueFont);
            addMetaLine(document, "Status: ", order.getStatus().name(), labelFont, valueFont);
            addMetaLine(document, "Order Date: ",
                    order.getCreatedAt() != null ? DATE_FORMATTER.format(order.getCreatedAt()) : "-",
                    labelFont, valueFont);

            Paragraph spacer = new Paragraph(" ");
            spacer.setSpacingAfter(8f);
            document.add(spacer);

            PdfPTable table = packingSlip ? createPackingSlipTable(order) : createInvoiceTable(order);
            document.add(table);

            if (!packingSlip) {
                Paragraph total = new Paragraph(
                        "Total Amount: " + formatCurrency(order.getTotalAmount()),
                        totalFont
                );
                total.setAlignment(Element.ALIGN_RIGHT);
                total.setSpacingBefore(14f);
                document.add(total);
            } else {
                Paragraph note = new Paragraph(
                        "Verify all item quantities and mark each checkbox before sealing shipment.",
                        subtitleFont
                );
                note.setSpacingBefore(14f);
                document.add(note);
            }

            document.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new IllegalStateException("Failed to generate PDF for order #" + order.getId(), e);
        }
    }

    private PdfPTable createInvoiceTable(OrderResponseDto order) {
        PdfPTable table = new PdfPTable(new float[]{3.2f, 1.8f, 0.9f, 1.4f, 1.5f});
        table.setWidthPercentage(100);
        addHeaderCells(table, "Product", "SKU", "Qty", "Unit Price", "Line Total");

        for (OrderItemResponseDto item : order.getItems()) {
            table.addCell(bodyCell(item.getProductName(), Element.ALIGN_LEFT));
            table.addCell(bodyCell(item.getProductSku(), Element.ALIGN_LEFT));
            table.addCell(bodyCell(String.valueOf(item.getQuantity()), Element.ALIGN_RIGHT));
            table.addCell(bodyCell(formatCurrency(item.getUnitPrice()), Element.ALIGN_RIGHT));
            table.addCell(bodyCell(formatCurrency(item.getLineTotal()), Element.ALIGN_RIGHT));
        }
        return table;
    }

    static String formatCurrency(BigDecimal amount) {
        return "$" + String.format(Locale.US, "%.2f", amount != null ? amount : BigDecimal.ZERO);
    }

    private PdfPTable createPackingSlipTable(OrderResponseDto order) {
        PdfPTable table = new PdfPTable(new float[]{3.6f, 2.0f, 1.0f, 1.2f});
        table.setWidthPercentage(100);
        addHeaderCells(table, "Product", "SKU", "Qty", "Packed");

        for (OrderItemResponseDto item : order.getItems()) {
            table.addCell(bodyCell(item.getProductName(), Element.ALIGN_LEFT));
            table.addCell(bodyCell(item.getProductSku(), Element.ALIGN_LEFT));
            table.addCell(bodyCell(String.valueOf(item.getQuantity()), Element.ALIGN_RIGHT));
            table.addCell(bodyCell("[   ]", Element.ALIGN_CENTER));
        }
        return table;
    }

    private void addMetaLine(Document document, String label, String value, Font labelFont, Font valueFont)
            throws DocumentException {
        Paragraph p = new Paragraph();
        p.add(new Phrase(label, labelFont));
        p.add(new Phrase(value != null ? value : "-", valueFont));
        p.setSpacingAfter(3f);
        document.add(p);
    }

    private void addHeaderCells(PdfPTable table, String... headers) {
        Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.WHITE);
        Color headerBg = new Color(30, 41, 59);
        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, headerFont));
            cell.setBackgroundColor(headerBg);
            cell.setPadding(7f);
            cell.setBorderColor(headerBg);
            table.addCell(cell);
        }
    }

    private PdfPCell bodyCell(String text, int alignment) {
        Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, new Color(15, 23, 42));
        PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "", cellFont));
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(6f);
        cell.setBorderColor(new Color(226, 232, 240));
        return cell;
    }
}
