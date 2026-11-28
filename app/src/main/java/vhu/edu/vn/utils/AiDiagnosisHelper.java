package vhu.edu.vn.utils;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
import vhu.edu.vn.BuildConfig;
import vhu.edu.vn.data.local.AppExecutors;
import vhu.edu.vn.data.local.entity.InventoryPartEntity;

/**
 * Provides AI-assisted diagnosis & quote suggestions using Gemini API when configured,
 * with a deterministic offline keyword + inventory-matching fallback for reliable demos.
 */
public final class AiDiagnosisHelper {
    public static final class SuggestionResult {
        public final String diagnosisNote;
        public final double suggestedLaborFee;
        public final List<InventoryPartEntity> suggestedParts;
        public final String sourceLabel;

        public SuggestionResult(
                String diagnosisNote,
                double suggestedLaborFee,
                List<InventoryPartEntity> suggestedParts,
                String sourceLabel
        ) {
            this.diagnosisNote = diagnosisNote;
            this.suggestedLaborFee = suggestedLaborFee;
            this.suggestedParts = suggestedParts != null ? suggestedParts : Collections.emptyList();
            this.sourceLabel = sourceLabel;
        }
    }

    public interface Callback {
        void onResult(SuggestionResult result);
    }

    private AiDiagnosisHelper() { }

    public static void suggestDiagnosis(
            String deviceType,
            String brandModel,
            String customerNote,
            List<InventoryPartEntity> inventoryParts,
            Callback callback
    ) {
        List<InventoryPartEntity> safeParts = inventoryParts != null ? new ArrayList<>(inventoryParts) : Collections.emptyList();
        AppExecutors.getInstance().diskIO().execute(() -> {
            SuggestionResult result = tryGeminiApi(deviceType, brandModel, customerNote, safeParts);
            if (result == null) {
                result = offlineSmartSuggest(deviceType, brandModel, customerNote, safeParts);
            }
            final SuggestionResult finalResult = result;
            AppExecutors.getInstance().mainThread().execute(() -> callback.onResult(finalResult));
        });
    }

    private static String readGeminiApiKey() {
        try {
            Field f = BuildConfig.class.getField("GEMINI_API_KEY");
            Object val = f.get(null);
            if (val instanceof String) {
                String key = ((String) val).trim();
                if (!key.isEmpty() && !"MY_GEMINI_API_KEY".equals(key)) {
                    return key;
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static SuggestionResult tryGeminiApi(
            String deviceType,
            String brandModel,
            String customerNote,
            List<InventoryPartEntity> inventoryParts
    ) {
        String apiKey = readGeminiApiKey();
        if (apiKey.isEmpty()) return null;

        HttpURLConnection conn = null;
        try {
            StringBuilder partList = new StringBuilder();
            for (InventoryPartEntity p : inventoryParts) {
                if (p.getQuantity() > 0) {
                    partList.append("- id=").append(p.getId())
                            .append(", name=\"").append(p.getPartName()).append("\"")
                            .append(", category=\"").append(p.getCategory()).append("\"")
                            .append(", price=").append((long) p.getSellingPrice())
                            .append(", stock=").append(p.getQuantity()).append("\n");
                }
            }

            String prompt = "Bạn là kỹ thuật viên trưởng tại trung tâm sửa chữa iFixPro. "
                    + "Hãy chẩn đoán ngắn gọn (2-3 câu tiếng Việt) và đề xuất báo giá cho thiết bị:\n"
                    + "- Loại: " + (deviceType != null ? deviceType : "") + "\n"
                    + "- Model: " + (brandModel != null ? brandModel : "") + "\n"
                    + "- Lỗi khách báo: " + (customerNote != null ? customerNote : "") + "\n"
                    + "- Linh kiện còn hàng trong kho:\n" + partList + "\n"
                    + "Trả về DUY NHẤT JSON hợp lệ theo mẫu: "
                    + "{\"diagnosis\":\"...\",\"laborFee\":200000,\"partIds\":[1]}";

            JSONObject requestBody = new JSONObject();
            JSONArray contents = new JSONArray();
            JSONObject content = new JSONObject();
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", prompt));
            content.put("parts", parts);
            contents.put(content);
            requestBody.put("contents", contents);

            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + apiKey);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setDoOutput(true);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(requestBody.toString().getBytes(StandardCharsets.UTF_8));
            }

            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                return null;
            }

            StringBuilder responseStr = new StringBuilder();
            try (InputStream is = conn.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    responseStr.append(line);
                }
            }

            JSONObject json = new JSONObject(responseStr.toString());
            String text = json.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text");

            int start = text.indexOf('{');
            int end = text.lastIndexOf('}');
            if (start < 0 || end <= start) return null;

            JSONObject parsed = new JSONObject(text.substring(start, end + 1));
            String diagnosis = parsed.optString("diagnosis", "").trim();
            double laborFee = Math.max(0.0, parsed.optDouble("laborFee", 150000.0));
            JSONArray partIds = parsed.optJSONArray("partIds");

            List<InventoryPartEntity> matched = new ArrayList<>();
            if (partIds != null) {
                for (int i = 0; i < partIds.length(); i++) {
                    int id = partIds.optInt(i, -1);
                    for (InventoryPartEntity p : inventoryParts) {
                        if (p.getId() == id && p.getQuantity() > 0 && !matched.contains(p)) {
                            matched.add(p);
                            break;
                        }
                    }
                }
            }
            if (diagnosis.isEmpty()) return null;
            return new SuggestionResult(diagnosis, laborFee, matched, "Gemini AI");
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static SuggestionResult offlineSmartSuggest(
            String deviceType,
            String brandModel,
            String customerNote,
            List<InventoryPartEntity> inventoryParts
    ) {
        String noteLower = (customerNote != null ? customerNote : "").toLowerCase(Locale.ROOT);
        String modelLower = (brandModel != null ? brandModel : "").toLowerCase(Locale.ROOT);
        String combined = noteLower + " " + modelLower;

        List<InventoryPartEntity> matchedParts = new ArrayList<>();
        StringBuilder diagnosis = new StringBuilder();
        double laborFee = 150000.0;

        if (containsAny(combined, "màn", "man hinh", "vỡ", "nứt", "sọc", "cảm ứng", "tối", "oled", "lcd", "screen")) {
            diagnosis.append("Kiểm tra cụm màn hình và cáp kết nối hiển thị: phát hiện lỗi hiển thị/cảm ứng, đề xuất thay cụm màn hình mới và test lại độ sáng/cảm ứng.");
            laborFee = 200000.0;
            addMatchingPart(inventoryParts, matchedParts, "màn", "screen", "oled", "lcd");
        } else if (containsAny(combined, "pin", "chai", "phồng", "sập nguồn", "tụt", "battery")) {
            diagnosis.append("Đo dung lượng và nội trở pin: pin suy giảm hiệu năng/chai cell, đề xuất thay pin mới chuẩn dung lượng và kiểm tra dòng sạc.");
            laborFee = 150000.0;
            addMatchingPart(inventoryParts, matchedParts, "pin", "battery");
        } else if (containsAny(combined, "ssd", "ổ cứng", "o cung", "nvme", "chậm", "boot", "không nhận ổ")) {
            diagnosis.append("Kiểm tra sức khỏe ổ cứng: tốc độ đọc/ghi suy giảm hoặc lỗi phân vùng hệ thống, đề xuất thay/nâng cấp SSD và cài lại hệ điều hành.");
            laborFee = 150000.0;
            addMatchingPart(inventoryParts, matchedParts, "ssd", "nvme", "ổ cứng");
        } else if (containsAny(combined, "ram", "lag", "treo", "đơ", "nâng cấp")) {
            diagnosis.append("Kiểm tra bộ nhớ RAM và khe cắm: dung lượng hoặc tiếp xúc RAM không ổn định, đề xuất vệ sinh khe RAM / nâng cấp thanh RAM mới.");
            laborFee = 100000.0;
            addMatchingPart(inventoryParts, matchedParts, "ram", "ddr");
        } else if (containsAny(combined, "cpu", "nóng", "quạt", "tản nhiệt", "keo", "tắt đột ngột")) {
            diagnosis.append("Kiểm tra hệ thống tản nhiệt và mạch cấp nguồn CPU: keo tản nhiệt khô, bụi bẩn khe gió gây quá nhiệt; đề xuất vệ sinh toàn bộ, tra keo tản nhiệt và kiểm tra VRM.");
            laborFee = 250000.0;
            addMatchingPart(inventoryParts, matchedParts, "keo", "quạt", "fan", "cpu");
        } else if (containsAny(combined, "sạc", "nguồn", "không lên", "chập", "nước", "main")) {
            diagnosis.append("Đo tổng trở mạch nguồn và chân sạc: nghi ngờ lỗi IC sạc/nguồn hoặc oxy hóa nhẹ trên mainboard, cần xử lý mạch và test ổn định 24h.");
            laborFee = 300000.0;
            addMatchingPart(inventoryParts, matchedParts, "sạc", "cổng", "ic", "nguồn");
        } else {
            String devLabel = Constants.DEVICE_TYPE_LAPTOP.equals(deviceType) ? "Laptop"
                    : (Constants.DEVICE_TYPE_TABLET.equals(deviceType) ? "Tablet" : "Điện thoại");
            diagnosis.append("Kiểm tra tổng quát phần cứng/phần mềm trên ")
                    .append(devLabel)
                    .append(": xác nhận tình trạng theo mô tả khách hàng, vệ sinh tiếp xúc và chạy kiểm thử ổn định các chức năng chính.");
            laborFee = 150000.0;
        }

        return new SuggestionResult(
                diagnosis.toString(),
                laborFee,
                matchedParts,
                "Gợi ý thông minh (Offline)"
        );
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    private static void addMatchingPart(
            List<InventoryPartEntity> inventoryParts,
            List<InventoryPartEntity> target,
            String... keywords
    ) {
        for (InventoryPartEntity part : inventoryParts) {
            if (part.getQuantity() <= 0) continue;
            String haystack = ((part.getPartName() != null ? part.getPartName() : "")
                    + " " + (part.getCategory() != null ? part.getCategory() : "")).toLowerCase(Locale.ROOT);
            if (containsAny(haystack, keywords)) {
                target.add(part);
                return;
            }
        }
    }
}
