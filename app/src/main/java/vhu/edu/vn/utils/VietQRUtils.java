package vhu.edu.vn.utils;

import android.graphics.Bitmap;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Generates offline EMVCo / NAPAS 247 VietQR payloads and QR bitmaps
 * compatible with Vietnamese banking apps.
 */
public final class VietQRUtils {
    private VietQRUtils() { }

    public static String buildVietQrPayload(String bankBin, String accountNo, long amountVnd, String description) {
        String cleanBin = bankBin != null ? bankBin.trim() : Constants.VIETQR_BANK_BIN;
        String cleanAcc = accountNo != null ? accountNo.trim() : Constants.VIETQR_ACCOUNT_NO;
        String cleanDesc = sanitizeAscii(description, 50);

        String beneficiaryInfo = tlv("00", cleanBin) + tlv("01", cleanAcc);
        String merchantAccountInfo = tlv("00", "A000000727")
                + tlv("01", beneficiaryInfo)
                + tlv("02", "QRIBFTTA");

        StringBuilder payload = new StringBuilder();
        payload.append(tlv("00", "01")); // Payload Format Indicator
        payload.append(tlv("01", amountVnd > 0 ? "12" : "11")); // 12 = Dynamic QR, 11 = Static QR
        payload.append(tlv("38", merchantAccountInfo));
        payload.append(tlv("53", "704")); // VND currency code
        if (amountVnd > 0) {
            payload.append(tlv("54", String.valueOf(amountVnd)));
        }
        payload.append(tlv("58", "VN"));
        if (!cleanDesc.isEmpty()) {
            payload.append(tlv("62", tlv("08", cleanDesc)));
        }

        String withoutCrc = payload.toString() + "6304";
        return withoutCrc + crc16Ccitt(withoutCrc);
    }

    public static Bitmap generateVietQrBitmap(long amountVnd, String ticketCode, int width, int height) {
        String code = ticketCode != null ? ticketCode.trim().replaceAll("^#", "") : "";
        String desc = code.isEmpty() ? "IFIXPRO THANH TOAN" : ("IFIXPRO " + code);
        String payload = buildVietQrPayload(Constants.VIETQR_BANK_BIN, Constants.VIETQR_ACCOUNT_NO, amountVnd, desc);
        return QRCodeUtils.generateQRCodeBitmap(payload, width, height);
    }

    private static String tlv(String tag, String value) {
        String v = value != null ? value : "";
        return tag + String.format(Locale.ROOT, "%02d", v.length()) + v;
    }

    private static String sanitizeAscii(String input, int maxLen) {
        if (input == null) return "";
        String cleaned = input.trim().replaceAll("[^A-Za-z0-9\\s\\-]", "");
        if (cleaned.length() > maxLen) {
            cleaned = cleaned.substring(0, maxLen);
        }
        return cleaned.trim();
    }

    private static String crc16Ccitt(String input) {
        int crc = 0xFFFF;
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = (crc << 1) ^ 0x1021;
                } else {
                    crc <<= 1;
                }
                crc &= 0xFFFF;
            }
        }
        return String.format(Locale.ROOT, "%04X", crc);
    }
}
