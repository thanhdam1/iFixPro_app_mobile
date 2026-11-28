# iFixPro — Hệ thống Quản lý Sửa chữa & Bảo hành Điện tử

Ứng dụng Android (Java, Material 3, Room Database) hỗ trợ quản lý toàn diện quy trình tiếp nhận, chẩn đoán, báo giá, kho linh kiện, thanh toán VietQR và sổ bảo hành điện tử (e-Warranty) cho trung tâm sửa chữa điện thoại, laptop và máy tính bảng.

---

## 1. Nhu cầu thực tế giải quyết

- **Khách hàng**: Tự tạo phiếu hoặc tra cứu tiến độ sửa chữa bằng mã QR / số điện thoại, xem sơ đồ tình trạng máy lúc tiếp nhận, duyệt báo giá minh bạch trước khi sửa, thanh toán nhanh qua VietQR và theo dõi thời hạn bảo hành điện tử.
- **Lễ tân**: Tiếp nhận thiết bị nhanh qua form nhiều bước, đánh dấu vị trí trầy xước trực tiếp trên **Bản đồ Canvas**, xuất hóa đơn PDF và quản lý bàn giao.
- **Kỹ thuật viên**: Quét mã QR để mở nhanh phiếu sửa chữa, xem lại sơ đồ trầy xước lúc tiếp nhận, nhận **AI gợi ý chẩn đoán & báo giá** (Gemini API kèm fallback thông minh offline), chọn linh kiện từ kho và cập nhật tiến độ sửa.
- **Quản lý**: Theo dõi tổng quan tài chính (Doanh thu, Giá vốn, Lợi nhuận thuần, Biên lợi nhuận), biểu đồ doanh thu theo ngày, biểu đồ Donut phân bố trạng thái phiếu, cảnh báo linh kiện sắp hết kho và quản lý nhân sự.

---

## 2. Luồng hoạt động tổng thể

```mermaid
flowchart LR
    A["Tiếp nhận (RECEIVED)"] --> B["Kiểm tra (DIAGNOSING)"]
    B --> C["Chờ duyệt giá (WAITING_APPROVAL)"]
    C -->|"Khách đồng ý + Trừ kho"| D["Đã duyệt (APPROVED)"]
    C -->|"Khách từ chối"| X["Từ chối (REJECTED)"]
    D --> E["Đang sửa (REPAIRING)"]
    E --> F["Hoàn tất (COMPLETED)"]
    F -->|"Lập hóa đơn / VietQR"| G["Đã bàn giao (DELIVERED)"]
```

1. **Tiếp nhận (`RECEIVED`)**: Lễ tân tạo phiếu (kèm đánh dấu trầy xước trên `ScratchMapView`) hoặc Khách hàng tự tạo qua **Cổng QR Khách hàng** (kèm ước tính chi phí sơ bộ & ảnh hiện trạng).
2. **Chẩn đoán & Báo giá (`DIAGNOSING` → `WAITING_APPROVAL`)**: Kỹ thuật viên quét QR, sử dụng `AiDiagnosisHelper` để gợi ý chẩn đoán, chọn linh kiện và nhập tiền công gửi khách.
3. **Duyệt báo giá & Trừ kho (`APPROVED` / `REJECTED`)**: Khi khách đồng ý, hệ thống chạy transaction nguyên tử (`runInTransaction`) kiểm tra tồn kho và trừ số lượng linh kiện; nếu hủy từ trạng thái đã giữ kho thì tự động hoàn kho.
4. **Thanh toán & Bảo hành (`COMPLETED` → `DELIVERED`)**: Sinh mã **VietQR động** (chuẩn EMVCo/NAPAS 247 chạy 100% offline), hỗ trợ giảm giá, xuất hóa đơn PDF và tự động kích hoạt **Sổ bảo hành điện tử** (+180 ngày).

---

## 3. Tính năng nổi bật

- **Bản đồ đánh dấu trầy xước (`ScratchMapView`)**: Vẽ/chấm điểm trực tiếp trên sơ đồ mặt trước & mặt sau (Phone, Tablet, Laptop), xuất ảnh PNG lưu vào hồ sơ thiết bị để Kỹ thuật viên và Khách hàng đối chiếu.
- **AI Gợi ý chẩn đoán & báo giá (`AiDiagnosisHelper`)**: Kết nối Gemini API (`gemini-2.5-flash`) khi có `GEMINI_API_KEY`, tự động chuyển sang bộ khớp từ khóa & tồn kho thông minh offline (`offlineSmartSuggest`) khi mất mạng.
- **VietQR động offline (`VietQRUtils`)**: Tạo payload chuẩn NAPAS 247 / EMVCo kèm CRC16-CCITT, tự điền số tiền và nội dung chuyển khoản `IFIXPRO <mã phiếu>` khi quét bằng app ngân hàng.
- **Ước tính chi phí & e-Warranty cho Khách hàng**: Dự đoán khoảng chi phí & thời gian xử lý ngay khi nhập mô tả lỗi; tự tính ngày hết hạn và số ngày bảo hành còn lại.
- **Giao diện đồng bộ Olive – Cream**: Thanh điều hướng viên thuốc trượt mượt (`ObjectAnimator` + `OvershootInterpolator`), biểu đồ đường cong doanh thu (`MPAndroidChart`) có tooltip chi tiết và biểu đồ Donut phân bố trạng thái phiếu.

---

## 4. Công nghệ & Kiến trúc

- **Ngôn ngữ & SDK**: Java 11, Android SDK (`minSdk 24`, `targetSdk 36`, `compileSdk 36.1`)
- **Kiến trúc**: MVVM + Repository Pattern + `LiveData` + `AppExecutors`
- **Cơ sở dữ liệu**: Room Database (`2.7.0`) với transaction đồng bộ cho nghiệp vụ kho & hóa đơn
- **Thư viện chính**:
  - Material Components (`1.12.0`), ViewBinding, ConstraintLayout, RecyclerView
  - ZXing Android Embedded (`4.3.0`) & ZXing Core (`3.5.3`) cho quét và tạo mã QR/VietQR
  - MPAndroidChart (`v3.1.0`) cho biểu đồ doanh thu & phân bố trạng thái
  - Secrets Gradle Plugin (`2.0.1`) quản lý cấu hình `.env`

### Cấu trúc thư mục chính

```text
app/src/main/java/vhu/edu/vn/
├── MainActivity.java                  # Điều hướng theo vai trò + thanh pill nổi
├── data/
│   ├── local/                         # AppDatabase, DAO, Entity, Model
│   └── repository/                    # RepairTicketRepository, InventoryRepository, InvoiceRepository, UserRepository
├── ui/
│   ├── auth/                          # LoginActivity, LoginViewModel
│   ├── common/                        # ScratchMapView (Canvas đánh dấu trầy xước)
│   ├── customer/                      # CustomerHomeFragment, QrCustomerIntakeActivity, TicketTimelineActivity
│   ├── manager/                       # ManagerHomeFragment, InventoryManagementActivity, UserManagementActivity
│   ├── receptionist/                  # ReceptionistHomeFragment, CreateTicketActivity, PrintInvoiceActivity
│   └── technician/                    # TechnicianHomeFragment, QRScannerActivity, DiagnoseActivity
└── utils/                             # AiDiagnosisHelper, VietQRUtils, QRCodeUtils, SessionManager, UiFormatters
```

---

## 5. Hướng dẫn cài đặt & chạy dự án

1. **Clone repository**:
   ```bash
   git clone https://github.com/thanhdam1/iFixPro_app_mobile.git
   cd iFixPro_app_mobile
   ```
2. **Cấu hình Android SDK**:
   Tạo file `local.properties` ở thư mục gốc dự án trỏ đến Android SDK của bạn:
   ```properties
   sdk.dir=C:\\Users\\<YourUser>\\AppData\\Local\\Android\\Sdk
   ```
3. **(Tùy chọn) Cấu hình Gemini API Key**:
   Sao chép `.env.example` thành `.env` và bỏ chú thích dòng `GEMINI_API_KEY=...` nếu muốn dùng Gemini API trực tuyến (nếu bỏ qua, app vẫn hoạt động đầy đủ với bộ gợi ý offline).
4. **Build & Chạy**:
   Mở dự án bằng Android Studio hoặc chạy qua Gradle:
   ```bash
   gradle assembleDebug
   ```

---

## 6. Tài khoản Demo (Chế độ Debug)

Trên màn hình Đăng nhập ở bản build `debug`, bạn có thể bấm chọn nhanh ở mục **Truy cập nhanh (DEBUG MODE)** hoặc đăng nhập thủ công:

| Vai trò | Tên đăng nhập | Mật khẩu |
|---|---|---|
| Quản lý | `manager` | `123456` |
| Lễ tân | `letan` | `123456` |
| Kỹ thuật viên | `kythuat` | `123456` |
| Khách hàng | `khachhang` | `123456` |
