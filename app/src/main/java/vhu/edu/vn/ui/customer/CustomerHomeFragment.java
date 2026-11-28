package vhu.edu.vn.ui.customer;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import vhu.edu.vn.data.local.entity.InventoryPartEntity;
import vhu.edu.vn.data.repository.InventoryRepository;
import vhu.edu.vn.data.repository.RepairTicketRepository;
import vhu.edu.vn.databinding.FragmentCustomerHomeBinding;
import vhu.edu.vn.ui.adapter.TicketAdapter;
import vhu.edu.vn.ui.receptionist.PrintInvoiceActivity;
import vhu.edu.vn.ui.technician.QRScannerActivity;
import vhu.edu.vn.utils.AiDiagnosisHelper;
import vhu.edu.vn.utils.Constants;
import vhu.edu.vn.utils.QRCodeUtils;
import vhu.edu.vn.utils.SessionManager;
import vhu.edu.vn.utils.UiFormatters;
import vhu.edu.vn.utils.VietQRUtils;

public class CustomerHomeFragment extends Fragment {
    private FragmentCustomerHomeBinding binding;
    private RepairTicketRepository repository;
    private SessionManager sessionManager;
    private List<InventoryPartEntity> cachedInventoryParts = Collections.emptyList();
    private int currentTicketId = 0;
    private String currentTicketCode = "";
    private double currentTicketAmount = 0.0;
    private String selectedEvidencePhotoUri = null;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickEvidencePhotoLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri == null || binding == null || !isAdded()) return;
                try {
                    requireContext().getContentResolver().takePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                selectedEvidencePhotoUri = uri.toString();
                if (currentTicketId > 0) {
                    saveEvidencePhotoForTicket(currentTicketId, selectedEvidencePhotoUri);
                } else {
                    binding.btnSelectPhoto.setText("Đã chọn 1 ảnh");
                    binding.imgSelectedPhotoPreview.setImageURI(uri);
                    binding.imgSelectedPhotoPreview.setVisibility(View.VISIBLE);
                    Toast.makeText(requireContext(), "Đã chọn ảnh hiện trạng thiết bị", Toast.LENGTH_SHORT).show();
                }
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentCustomerHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        sessionManager = new SessionManager(requireContext());
        repository = new RepairTicketRepository(requireContext());

        if (sessionManager.isLoggedIn() && sessionManager.getFullName() != null) {
            binding.edtCustomerName.setText(sessionManager.getFullName());
        } else if (!sessionManager.isLoggedIn() && UiFormatters.isDebugBuild(requireContext())) {
            binding.edtCustomerName.setText("Lê Trần Tuấn Minh");
            binding.edtCustomerPhone.setText("0988776655");
            binding.edtDeviceName.setText("Dell Latitude");
            binding.edtImeiSerial.setText("C02X9082JG5H");
            binding.edtFaultNote.setText("Lỗi CPU");
        }

        setupMyTicketsList();
        setupQuickEstimator();
        setupClickListeners();
    }

    private void setupQuickEstimator() {
        new InventoryRepository(requireContext()).getAllParts().observe(getViewLifecycleOwner(), parts -> {
            cachedInventoryParts = parts != null ? parts : Collections.emptyList();
            updateQuickEstimate();
        });
        android.text.TextWatcher watcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateQuickEstimate();
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        };
        binding.edtFaultNote.addTextChangedListener(watcher);
        binding.edtDeviceName.addTextChangedListener(watcher);
        updateQuickEstimate();
    }

    private void updateQuickEstimate() {
        if (binding == null) return;
        String fault = textOf(binding.edtFaultNote);
        if (fault.length() < 3) {
            binding.cardQuickEstimate.setVisibility(View.GONE);
            return;
        }
        String device = textOf(binding.edtDeviceName);
        AiDiagnosisHelper.SuggestionResult suggestion = AiDiagnosisHelper.offlineSmartSuggest(
                Constants.DEVICE_TYPE_PHONE, device, fault, cachedInventoryParts);

        double partTotal = 0.0;
        StringBuilder partNote = new StringBuilder();
        for (InventoryPartEntity part : suggestion.suggestedParts) {
            partTotal += part.getSellingPrice();
            if (partNote.length() > 0) partNote.append(", ");
            partNote.append(part.getPartName());
        }
        double estMin = suggestion.suggestedLaborFee + partTotal;
        double estMax = estMin + 150000.0;

        String costText = "Chi phí dự kiến: " + UiFormatters.formatCurrency(estMin)
                + " – " + UiFormatters.formatCurrency(estMax);
        if (partNote.length() > 0) {
            costText += " (" + partNote + ")";
        }
        binding.tvQuickEstimateCost.setText(costText);
        binding.tvQuickEstimateEta.setText("Thời gian xử lý dự kiến: 30 – 90 phút · Kiểm tra miễn phí");
        binding.cardQuickEstimate.setVisibility(View.VISIBLE);
    }

    private void setupMyTicketsList() {
        if (!sessionManager.isLoggedIn() || sessionManager.getUserId() <= 0) {
            return;
        }
        TicketAdapter adapter = new TicketAdapter();
        adapter.setShowCustomerInfo(false);
        adapter.setOnTicketClickListener(item -> {
            if (item == null || item.ticket == null) return;
            Intent intent = new Intent(requireContext(), TicketTimelineActivity.class);
            intent.putExtra("ticket_id", item.ticket.getId());
            startActivity(intent);
        });
        binding.rvCustomerTickets.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvCustomerTickets.setAdapter(adapter);

        repository.getTicketsByCustomer(sessionManager.getUserId()).observe(getViewLifecycleOwner(), tickets -> {
            if (binding == null) return;
            boolean hasTickets = tickets != null && !tickets.isEmpty();
            binding.cardCustomerTickets.setVisibility(hasTickets ? View.VISIBLE : View.GONE);
            adapter.submitList(tickets);
        });
    }

    private void setupClickListeners() {
        binding.btnTopSearchGo.setOnClickListener(v -> {
            String input = binding.edtTopSearchCode.getText() != null ? binding.edtTopSearchCode.getText().toString().trim() : "";
            if (!input.isEmpty()) {
                searchAndLoadTicketByCode(input);
            } else {
                Toast.makeText(requireContext(), "Vui lòng nhập mã phiếu QR hoặc số điện thoại", Toast.LENGTH_SHORT).show();
            }
        });
        binding.edtTopSearchCode.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                binding.btnTopSearchGo.performClick();
                return true;
            }
            return false;
        });

        binding.btnTopScanQr.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), QRScannerActivity.class);
            intent.putExtra(QRScannerActivity.EXTRA_SCAN_MODE, QRScannerActivity.SCAN_MODE_CUSTOMER_LOOKUP);
            startActivity(intent);
        });

        binding.btnSubmitQrTicket.setOnClickListener(v -> submitIntakeForm());

        binding.btnSelectPhoto.setOnClickListener(v -> launchPhotoPicker());

        binding.btnCopyCode.setOnClickListener(v -> {
            if (!currentTicketCode.isEmpty()) {
                ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clip = ClipData.newPlainText("Mã phiếu iFixPro", currentTicketCode);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(clip);
                    Toast.makeText(requireContext(), "Đã sao chép mã: " + currentTicketCode, Toast.LENGTH_SHORT).show();
                }
            }
        });

        binding.btnShareTicket.setOnClickListener(v -> {
            if (!currentTicketCode.isEmpty()) {
                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                shareIntent.setType("text/plain");
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Mã phiếu sửa chữa iFixPro #" + currentTicketCode);
                shareIntent.putExtra(Intent.EXTRA_TEXT, "Kính gửi quý khách, Mã phiếu QR sửa chữa & bảo hành iFixPro của bạn là #"
                        + currentTicketCode + ".\nĐịa chỉ quầy tiếp nhận: 615 Âu Cơ, P. Phú Trung, Q. Tân Phú, TP.HCM.\nHotline: (028) 3860 4999.");
                startActivity(Intent.createChooser(shareIntent, "Chia sẻ mã phiếu iFixPro qua"));
            } else {
                Toast.makeText(requireContext(), "Chưa có thông tin mã phiếu để chia sẻ", Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnSubmitRating.setOnClickListener(v -> {
            if (currentTicketId > 0) {
                float rating = binding.ratingBarService.getRating();
                String feedback = binding.edtCustomerFeedback.getText() != null ? binding.edtCustomerFeedback.getText().toString().trim() : "";
                repository.saveCustomerRatingAndFeedback(currentTicketId, rating, feedback, new RepairTicketRepository.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        Toast.makeText(requireContext(), "Cảm ơn bạn đã gửi đánh giá " + (int) rating + " sao cho iFixPro!", Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onError(String message) {
                        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                Toast.makeText(requireContext(), "Cảm ơn bạn đã gửi đánh giá dịch vụ iFixPro!", Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnApproveQuote.setOnClickListener(v -> {
            if (currentTicketId > 0) {
                repository.approveTicketAndDeductStock(currentTicketId, new RepairTicketRepository.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        Toast.makeText(requireContext(), "Đã duyệt báo giá! Kỹ thuật viên sẽ tiến hành sửa ngay.", Toast.LENGTH_LONG).show();
                        binding.cardQuoteApprovalBox.setVisibility(View.GONE);
                    }

                    @Override
                    public void onError(String message) {
                        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });

        binding.btnRejectQuote.setOnClickListener(v -> {
            if (currentTicketId > 0) {
                repository.cancelTicketAndRestock(currentTicketId, Constants.TICKET_REJECTED, new RepairTicketRepository.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        Toast.makeText(requireContext(), "Đã từ chối báo giá. Lễ tân sẽ liên hệ bàn giao lại máy.", Toast.LENGTH_LONG).show();
                        binding.cardQuoteApprovalBox.setVisibility(View.GONE);
                    }

                    @Override
                    public void onError(String message) {
                        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });

        binding.btnNewSearch.setOnClickListener(v -> showQuickSearchDialog());

        binding.btnPrintTicket.setOnClickListener(v -> {
            if (currentTicketId > 0) {
                Intent intent = new Intent(requireContext(), PrintInvoiceActivity.class);
                intent.putExtra("ticket_id", currentTicketId);
                startActivity(intent);
            }
        });

        binding.btnViewProgressNow.setOnClickListener(v -> showTrackingView());

        binding.tabProgress.setOnClickListener(v -> switchTrackingTab(1));
        binding.tabPayment.setOnClickListener(v -> switchTrackingTab(2));
        binding.tabWarranty.setOnClickListener(v -> switchTrackingTab(3));

        binding.btnPrintPaymentInvoice.setOnClickListener(v -> {
            if (currentTicketId > 0) {
                Intent intent = new Intent(requireContext(), PrintInvoiceActivity.class);
                intent.putExtra("ticket_id", currentTicketId);
                startActivity(intent);
            } else {
                Toast.makeText(requireContext(), "Chưa có phiếu để xem biên nhận thanh toán", Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnAddEvidencePhoto.setOnClickListener(v -> launchPhotoPicker());

        binding.btnCallHotline.setOnClickListener(v -> {
            Intent dialIntent = new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:02838604999"));
            startActivity(dialIntent);
        });

        binding.btnOpenMaps.setOnClickListener(v -> {
            android.net.Uri mapUri = android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode("615 Âu Cơ, Phường Phú Trung, Tân Phú, TP.HCM"));
            Intent mapIntent = new Intent(Intent.ACTION_VIEW, mapUri);
            try {
                startActivity(mapIntent);
            } catch (Exception e) {
                Toast.makeText(requireContext(), "615 Âu Cơ, P. Phú Trung, Q. Tân Phú, TP.HCM", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void launchPhotoPicker() {
        pickEvidencePhotoLauncher.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void saveEvidencePhotoForTicket(int ticketId, String imageUri) {
        repository.updateDeviceEvidencePhotos(ticketId, imageUri, new RepairTicketRepository.ActionCallback() {
            @Override
            public void onSuccess() {
                if (binding == null || !isAdded()) return;
                displayEvidencePhoto(imageUri);
                Toast.makeText(requireContext(), "Đã cập nhật ảnh minh chứng tiếp nhận", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void displayEvidencePhoto(String imageUri) {
        if (binding == null) return;
        if (imageUri == null || imageUri.trim().isEmpty()) {
            binding.cardResultEvidencePhoto.setVisibility(View.GONE);
            binding.imgEvidencePhotoPreview.setVisibility(View.GONE);
            binding.layoutEvidencePlaceholder.setVisibility(View.VISIBLE);
            binding.tvEvidencePhotoTitle.setText("Hình Ảnh Minh Chứng Lúc Tiếp Nhận (0 ảnh)");
            return;
        }
        try {
            java.io.File localFile = new java.io.File(imageUri.trim());
            android.net.Uri parsed = localFile.exists()
                    ? android.net.Uri.fromFile(localFile)
                    : android.net.Uri.parse(imageUri.trim());
            binding.imgResultEvidencePhoto.setImageURI(parsed);
            binding.cardResultEvidencePhoto.setVisibility(View.VISIBLE);
            binding.imgEvidencePhotoPreview.setImageURI(parsed);
            binding.imgEvidencePhotoPreview.setVisibility(View.VISIBLE);
            binding.layoutEvidencePlaceholder.setVisibility(View.GONE);
            binding.tvEvidencePhotoTitle.setText("Hình Ảnh Minh Chứng Lúc Tiếp Nhận (1 ảnh)");
        } catch (Exception ignored) {
            binding.cardResultEvidencePhoto.setVisibility(View.GONE);
        }
    }

    private void switchTrackingTab(int tabIndex) {
        binding.viewTabProgress.setVisibility(tabIndex == 1 ? View.VISIBLE : View.GONE);
        binding.viewTabPayment.setVisibility(tabIndex == 2 ? View.VISIBLE : View.GONE);
        binding.viewTabWarranty.setVisibility(tabIndex == 3 ? View.VISIBLE : View.GONE);

        binding.tabProgress.setBackgroundTintList(ColorStateList.valueOf(tabIndex == 1 ? 0xFF658C26 : 0xFFFFFFFF));
        binding.tabProgress.setTextColor(tabIndex == 1 ? 0xFFFFFFFF : 0xFF4B5246);

        binding.tabPayment.setBackgroundTintList(ColorStateList.valueOf(tabIndex == 2 ? 0xFF658C26 : 0xFFFFFFFF));
        binding.tabPayment.setTextColor(tabIndex == 2 ? 0xFFFFFFFF : 0xFF4B5246);

        binding.tabWarranty.setBackgroundTintList(ColorStateList.valueOf(tabIndex == 3 ? 0xFF658C26 : 0xFFFFFFFF));
        binding.tabWarranty.setTextColor(tabIndex == 3 ? 0xFFFFFFFF : 0xFF4B5246);

        if (tabIndex == 2 && !currentTicketCode.isEmpty()) {
            binding.tvCashStep1.setText("1. Quý khách xuất trình Mã phiếu QR #" + currentTicketCode + " cho nhân viên Lễ tân tại quầy.");
            updateCustomerVietQr();
        }
    }

    private void updateCustomerVietQr() {
        if (binding == null) return;
        if (currentTicketCode.isEmpty() || currentTicketAmount <= 0.0) {
            binding.cardCustomerVietQr.setVisibility(View.GONE);
            return;
        }
        long amountVnd = Math.round(currentTicketAmount);
        Bitmap vietQr = VietQRUtils.generateVietQrBitmap(amountVnd, currentTicketCode, 420, 420);
        if (vietQr != null) {
            binding.imgCustomerVietQr.setImageBitmap(vietQr);
            binding.tvCustomerVietQrDetails.setText(
                    Constants.VIETQR_BANK_NAME + " · STK: " + Constants.VIETQR_ACCOUNT_NO
                            + "\nChủ TK: " + Constants.VIETQR_ACCOUNT_NAME
                            + "\nSố tiền: " + UiFormatters.formatCurrency(currentTicketAmount)
                            + "\nNội dung: IFIXPRO " + currentTicketCode
            );
            binding.cardCustomerVietQr.setVisibility(View.VISIBLE);
        } else {
            binding.cardCustomerVietQr.setVisibility(View.GONE);
        }
    }

    private void submitIntakeForm() {
        String name = textOf(binding.edtCustomerName);
        String phone = textOf(binding.edtCustomerPhone);
        String deviceName = textOf(binding.edtDeviceName);
        String serialTag = textOf(binding.edtImeiSerial);
        String faultNote = textOf(binding.edtFaultNote);

        if (name.isEmpty()) {
            showError("Vui lòng nhập họ và tên khách hàng");
            return;
        }
        if (phone.isEmpty() || phone.length() < 8) {
            showError("Vui lòng nhập số điện thoại hợp lệ");
            return;
        }
        if (deviceName.isEmpty()) {
            showError("Vui lòng nhập tên thiết bị / dịch vụ");
            return;
        }
        if (faultNote.isEmpty()) {
            showError("Vui lòng mô tả chi tiết sự cố phần cứng/phần mềm");
            return;
        }

        binding.btnSubmitQrTicket.setEnabled(false);
        binding.btnSubmitQrTicket.setText("Đang khởi tạo phiếu...");

        int userId = sessionManager.isLoggedIn() ? sessionManager.getUserId() : 1;

        repository.createTicketIntake(
                name,
                phone,
                Constants.DEVICE_TYPE_PHONE,
                deviceName,
                serialTag.isEmpty() ? "Không có" : serialTag,
                "",
                "Tiếp nhận qua mã QR Khách hàng",
                faultNote,
                userId,
                new RepairTicketRepository.TicketCreateCallback() {
                    @Override
                    public void onSuccess(int ticketId, String ticketCode) {
                        binding.btnSubmitQrTicket.setEnabled(true);
                        binding.btnSubmitQrTicket.setText("Tạo Phiếu & Nhận Mã QR");
                        currentTicketId = ticketId;
                        currentTicketCode = ticketCode;
                        if (selectedEvidencePhotoUri != null) {
                            saveEvidencePhotoForTicket(ticketId, selectedEvidencePhotoUri);
                        } else {
                            displayEvidencePhoto(null);
                        }
                        showResultView(name, phone, deviceName, faultNote, ticketCode);
                    }

                    @Override
                    public void onError(String message) {
                        binding.btnSubmitQrTicket.setEnabled(true);
                        binding.btnSubmitQrTicket.setText("Tạo Phiếu & Nhận Mã QR");
                        showError(message);
                    }
                }
        );
    }

    private void showResultView(String name, String phone, String deviceName, String faultNote, String ticketCode) {
        binding.containerIntakeForm.setVisibility(View.GONE);
        binding.containerTracking.setVisibility(View.GONE);
        binding.containerTicketResult.setVisibility(View.VISIBLE);

        binding.tvDeviceTitle.setText(deviceName);
        binding.tvTicketCodeBadge.setText("#" + ticketCode);
        binding.tvResultCustomerName.setText(name);
        binding.tvResultPhone.setText(phone);
        binding.tvTrackingFaultNote.setText(faultNote);

        Bitmap qrBitmap = QRCodeUtils.generateQRCodeBitmap(ticketCode, 480, 480);
        if (qrBitmap != null) {
            binding.imgResultQrCode.setImageBitmap(qrBitmap);
        }

        String now = new SimpleDateFormat("HH:mm:ss, dd/MM/yyyy", Locale.getDefault()).format(new Date());
        binding.tvLogTime.setText(now);
    }

    private void showTrackingView() {
        binding.containerIntakeForm.setVisibility(View.GONE);
        binding.containerTicketResult.setVisibility(View.GONE);
        binding.containerTracking.setVisibility(View.VISIBLE);
        switchTrackingTab(1);
    }

    private void resetToFormState() {
        binding.containerTicketResult.setVisibility(View.GONE);
        binding.containerTracking.setVisibility(View.GONE);
        binding.containerIntakeForm.setVisibility(View.VISIBLE);

        binding.edtDeviceName.setText("");
        binding.edtImeiSerial.setText("");
        binding.edtFaultNote.setText("");
        binding.tvFormError.setVisibility(View.GONE);
    }

    private void showQuickSearchDialog() {
        com.google.android.material.textfield.TextInputLayout inputLayout = new com.google.android.material.textfield.TextInputLayout(requireContext());
        inputLayout.setHint("Nhập mã phiếu (FIX-...) hoặc Số điện thoại");
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        inputLayout.setPadding(pad, pad, pad, 0);

        com.google.android.material.textfield.TextInputEditText edtCode = new com.google.android.material.textfield.TextInputEditText(requireContext());
        edtCode.setSingleLine(true);
        inputLayout.addView(edtCode);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Tra Cứu Hồ Sơ Phiếu QR")
                .setMessage("Nhập mã phiếu, số điện thoại hoặc chọn quét camera để tra cứu hồ sơ sửa chữa.")
                .setView(inputLayout)
                .setNeutralButton("Quét Camera", (d, w) -> {
                    Intent intent = new Intent(requireContext(), QRScannerActivity.class);
                    intent.putExtra(QRScannerActivity.EXTRA_SCAN_MODE, QRScannerActivity.SCAN_MODE_CUSTOMER_LOOKUP);
                    startActivity(intent);
                })
                .setNegativeButton("Tạo phiếu mới", (d, w) -> resetToFormState())
                .setPositiveButton("Tra cứu ngay", (d, w) -> {
                    String input = edtCode.getText() != null ? edtCode.getText().toString().trim() : "";
                    if (!input.isEmpty()) {
                        searchAndLoadTicketByCode(input);
                    }
                })
                .show();
    }

    private void searchAndLoadTicketByCode(String query) {
        repository.findTicketsByCodeOrPhone(query, new RepairTicketRepository.TicketListCallback() {
            @Override
            public void onSuccess(java.util.List<vhu.edu.vn.data.local.model.TicketWithDetails> tickets) {
                if (!isAdded() || binding == null || tickets == null || tickets.isEmpty()) return;
                if (tickets.size() == 1) {
                    displayLoadedTicket(tickets.get(0));
                    return;
                }
                String[] labels = new String[tickets.size()];
                for (int i = 0; i < tickets.size(); i++) {
                    vhu.edu.vn.data.local.model.TicketWithDetails item = tickets.get(i);
                    String code = item.ticket != null ? item.ticket.getTicketCode() : "";
                    String device = item.device != null ? item.device.getBrandModel() : "Thiết bị";
                    String status = item.ticket != null ? UiFormatters.statusStyle(item.ticket.getStatus()).label : "";
                    labels[i] = "#" + code + " · " + device + " (" + status + ")";
                }
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Chọn phiếu sửa chữa (" + tickets.size() + ")")
                        .setItems(labels, (d, which) -> displayLoadedTicket(tickets.get(which)))
                        .show();
            }

            @Override
            public void onError(String message) {
                if (!isAdded()) return;
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void displayLoadedTicket(vhu.edu.vn.data.local.model.TicketWithDetails details) {
        if (details == null || details.ticket == null || binding == null) return;
        currentTicketId = details.ticket.getId();
        currentTicketCode = details.ticket.getTicketCode();
        currentTicketAmount = details.ticket.getTotalCost() > 0 ? details.ticket.getTotalCost() : details.ticket.getLaborFee();
        updateCustomerVietQr();

        String devName = details.device != null ? details.device.getBrandModel() : "Thiết bị sửa chữa";
        String custName = details.customer != null ? details.customer.getFullName() : "Khách hàng";
        String custPhone = details.customer != null ? details.customer.getPhone() : "";
        String note = details.ticket.getCustomerNote() != null ? details.ticket.getCustomerNote() : "";
        String imagePath = details.device != null ? details.device.getImagePath() : "";

        showResultView(custName, custPhone, devName, note, currentTicketCode);
        displayEvidencePhoto(imagePath);
        updateWarrantyCard(details);

        if (Constants.TICKET_WAITING_APPROVAL.equals(details.ticket.getStatus())) {
            binding.cardQuoteApprovalBox.setVisibility(View.VISIBLE);
            binding.tvQuoteLaborFee.setText(UiFormatters.formatCurrency(details.ticket.getLaborFee()));
            binding.tvQuoteTotalCost.setText(UiFormatters.formatCurrency(details.ticket.getTotalCost() > 0 ? details.ticket.getTotalCost() : details.ticket.getLaborFee()));
        } else {
            binding.cardQuoteApprovalBox.setVisibility(View.GONE);
        }

        Toast.makeText(requireContext(), "Đã tải xong hồ sơ phiếu #" + currentTicketCode, Toast.LENGTH_SHORT).show();
    }

    private void updateWarrantyCard(vhu.edu.vn.data.local.model.TicketWithDetails details) {
        if (binding == null || details == null || details.ticket == null) return;
        String status = details.ticket.getStatus();
        if (Constants.TICKET_DELIVERED.equals(status) || Constants.TICKET_COMPLETED.equals(status)) {
            long startMs = details.ticket.getUpdatedAt() > 0 ? details.ticket.getUpdatedAt() : details.ticket.getCreatedAt();
            long sixMonthsMs = 180L * 24L * 60L * 60L * 1000L;
            long expiryMs = startMs + sixMonthsMs;
            long daysLeft = Math.max(0L, (expiryMs - System.currentTimeMillis()) / (24L * 60L * 60L * 1000L));
            SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
            binding.tvWarrantyStatusBadge.setText("Đang còn bảo hành (Còn " + daysLeft + " ngày)");
            binding.tvWarrantyDates.setText("Kích hoạt: " + df.format(new Date(startMs))
                    + " · Hết hạn: " + df.format(new Date(expiryMs))
                    + " (Mã QR #" + details.ticket.getTicketCode() + ")");
        } else {
            binding.tvWarrantyStatusBadge.setText("Thời hạn bảo hành: 06 tháng qua Mã QR");
            binding.tvWarrantyDates.setText("Sổ bảo hành điện tử sẽ được kích hoạt tự động sau khi lễ tân xác nhận thu tiền tại quầy.");
        }
    }

    private void showError(String message) {
        binding.tvFormError.setVisibility(View.VISIBLE);
        binding.tvFormError.setText(message);
    }

    private String textOf(com.google.android.material.textfield.TextInputEditText edt) {
        return edt.getText() != null ? edt.getText().toString().trim() : "";
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
