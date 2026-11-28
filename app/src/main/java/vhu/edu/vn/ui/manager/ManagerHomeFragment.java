package vhu.edu.vn.ui.manager;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import com.github.mikephil.charting.components.MarkerView;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.utils.MPPointF;
import com.google.android.material.button.MaterialButton;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;
import vhu.edu.vn.R;
import vhu.edu.vn.data.local.AppDatabase;
import vhu.edu.vn.data.local.entity.InventoryPartEntity;
import vhu.edu.vn.data.local.model.InvoiceWithTicket;
import vhu.edu.vn.data.local.model.TicketWithDetails;
import vhu.edu.vn.databinding.FragmentManagerHomeBinding;
import vhu.edu.vn.utils.Constants;
import vhu.edu.vn.utils.DailyInvoiceTotals;
import vhu.edu.vn.utils.TicketSearch;
import vhu.edu.vn.utils.UiFormatters;

public class ManagerHomeFragment extends Fragment {
    private FragmentManagerHomeBinding binding;
    private List<InvoiceWithTicket> allInvoices = Collections.emptyList();
    private int selectedDays = 7;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        binding = FragmentManagerHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        binding.btnHeaderRestock.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), InventoryManagementActivity.class))
        );
        binding.cardLowStockKpi.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), InventoryManagementActivity.class);
            intent.putExtra(InventoryManagementActivity.EXTRA_LOW_STOCK_ONLY, true);
            startActivity(intent);
        });

        binding.btnQuickRestockAll.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), InventoryManagementActivity.class);
            intent.putExtra(InventoryManagementActivity.EXTRA_LOW_STOCK_ONLY, true);
            startActivity(intent);
        });

        binding.chipReportPeriod.setOnCheckedStateChangeListener((group, checkedIds) -> {
            selectedDays = binding.chipThirtyDays.isChecked() ? 30 : 7;
            binding.tvDateRangePill.setText(selectedDays + " ngày gần nhất");
            renderBarChart();
        });

        java.util.Calendar cal = java.util.Calendar.getInstance();
        binding.tvHeroMonthBadge.setText("Tháng " + (cal.get(java.util.Calendar.MONTH) + 1));

        setupChartsAppearance();

        AppDatabase db = AppDatabase.getInstance(requireContext());
        db.invoiceDao().getAllInvoicesWithTicket().observe(getViewLifecycleOwner(), invoices -> {
            allInvoices = invoices != null ? invoices : Collections.emptyList();
            renderInvoiceHero();
            renderBarChart();
        });

        db.repairTicketDao().getAllTicketsWithDetails().observe(getViewLifecycleOwner(), this::renderOperationsAndPie);

        db.inventoryDao().getLowStockParts().observe(getViewLifecycleOwner(), parts -> {
            if (binding == null) return;
            int lowCount = parts != null ? parts.size() : 0;
            binding.tvMgrKpiLowStock.setText(String.valueOf(lowCount));

            binding.containerLowStockParts.removeAllViews();
            if (parts == null || parts.isEmpty()) {
                binding.cardLowStockAlertBox.setVisibility(View.GONE);
            } else {
                binding.cardLowStockAlertBox.setVisibility(View.VISIBLE);
                binding.tvLowStockTitle.setText("LINH KIỆN SẮP HẾT KHO (" + lowCount + ")");
                binding.btnQuickRestockAll.setText(lowCount > 3 ? "Xem tất cả (" + lowCount + ")" : "Nhập kho");
                int limit = Math.min(parts.size(), 3);
                for (int i = 0; i < limit; i++) {
                    addLowStockRow(parts.get(i));
                }
            }
        });
    }

    private void addLowStockRow(InventoryPartEntity part) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        params.bottomMargin = dp(8);
        row.setLayoutParams(params);
        row.setBackgroundResource(R.drawable.bg_step_card_inactive);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout infoBox = new LinearLayout(requireContext());
        infoBox.setOrientation(LinearLayout.VERTICAL);
        infoBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(requireContext());
        tvName.setTextAppearance(R.style.TextAppearance_iFixPro_Body);
        tvName.setText(part.getPartName());
        tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvName.setTextColor(ContextCompat.getColor(requireContext(), R.color.on_surface));
        tvName.setTypeface(tvName.getTypeface(), Typeface.BOLD);

        TextView tvStock = new TextView(requireContext());
        tvStock.setTextAppearance(R.style.TextAppearance_iFixPro_Label);
        tvStock.setText("Mã: " + part.getPartCode() + " · Tồn kho: " + part.getQuantity() + " (Ngưỡng: < " + part.getMinThreshold() + ")");
        tvStock.setTextColor(ContextCompat.getColor(requireContext(), R.color.error));

        infoBox.addView(tvName);
        infoBox.addView(tvStock);

        MaterialButton btnRestock = new MaterialButton(requireContext());
        btnRestock.setText("+ Nhập");
        btnRestock.setTextColor(0xFFFFFFFF);
        btnRestock.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF658C26));
        btnRestock.setCornerRadius(dp(18));
        btnRestock.setInsetTop(0);
        btnRestock.setInsetBottom(0);
        btnRestock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btnRestock.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), InventoryManagementActivity.class);
            startActivity(intent);
        });

        row.addView(infoBox);
        row.addView(btnRestock);
        binding.containerLowStockParts.addView(row);
    }

    private void setupChartsAppearance() {
        int textColor = 0xFF787E71;
        int gridColor = 0xFFE8EAE2;

        binding.lineChartRevenue.getDescription().setEnabled(false);
        binding.lineChartRevenue.getLegend().setEnabled(false);
        binding.lineChartRevenue.getAxisRight().setEnabled(false);
        binding.lineChartRevenue.setExtraBottomOffset(6f);
        binding.lineChartRevenue.setTouchEnabled(true);
        binding.lineChartRevenue.setPinchZoom(false);
        binding.lineChartRevenue.setScaleEnabled(false);
        binding.lineChartRevenue.setNoDataText(getString(R.string.no_invoice_period));
        binding.lineChartRevenue.setNoDataTextColor(textColor);

        XAxis xAxis = binding.lineChartRevenue.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setDrawGridLines(false);
        xAxis.setDrawAxisLine(false);
        xAxis.setGranularity(1f);
        xAxis.setTextColor(textColor);

        binding.lineChartRevenue.getAxisLeft().setAxisMinimum(0f);
        binding.lineChartRevenue.getAxisLeft().setDrawAxisLine(false);
        binding.lineChartRevenue.getAxisLeft().setTextColor(textColor);
        binding.lineChartRevenue.getAxisLeft().setGridColor(gridColor);
        binding.lineChartRevenue.getAxisLeft().enableGridDashedLine(8f, 6f, 0f);
        binding.lineChartRevenue.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                if (value >= 1_000_000f) {
                    return String.format(java.util.Locale.ROOT, "%.1ftr", value / 1_000_000f);
                }
                if (value >= 1_000f) {
                    return Math.round(value / 1_000f) + "k";
                }
                return String.valueOf(Math.round(value));
            }
        });

        binding.pieChartStatus.getDescription().setEnabled(false);
        binding.pieChartStatus.getLegend().setEnabled(false);
        binding.pieChartStatus.setUsePercentValues(false);
        binding.pieChartStatus.setDrawEntryLabels(false);
        binding.pieChartStatus.setHoleRadius(68f);
        binding.pieChartStatus.setTransparentCircleRadius(72f);
        binding.pieChartStatus.setHoleColor(0xFFFFFFFF);
        binding.pieChartStatus.setCenterTextColor(0xFF181A17);
        binding.pieChartStatus.setCenterTextSize(14f);
        binding.pieChartStatus.setNoDataText("Chưa có phiếu");
        binding.pieChartStatus.setNoDataTextColor(textColor);
    }

    private void renderInvoiceHero() {
        if (binding == null) return;
        double allTimeSum = 0.0;
        double estimatedPartCost = 0.0;
        for (InvoiceWithTicket row : allInvoices) {
            if (row.invoice != null && Double.isFinite(row.invoice.getFinalTotal())) {
                double total = row.invoice.getFinalTotal();
                allTimeSum += total;
                estimatedPartCost += total * 0.40; // Estimated 40% part import cost
            }
        }
        double estimatedNetProfit = Math.max(0.0, allTimeSum - estimatedPartCost);

        binding.tvTotalRevenueValue.setText(UiFormatters.formatCurrency(allTimeSum));
        binding.tvTotalPartCostValue.setText("-" + UiFormatters.formatCurrency(estimatedPartCost));
        binding.tvEstimatedProfitValue.setText(UiFormatters.formatCurrency(estimatedNetProfit));
        binding.tvInvoiceCountAllTime.setText(allInvoices.size() + " hóa đơn đã thanh toán thành công");
        int marginPct = allTimeSum > 0.0 ? (int) Math.round((estimatedNetProfit / allTimeSum) * 100.0) : 0;
        binding.tvHeroMargin.setText("Biên LN " + marginPct + "%");
    }

    private void renderBarChart() {
        if (binding == null) return;
        long now = System.currentTimeMillis();
        DailyInvoiceTotals totals = new DailyInvoiceTotals(now, selectedDays, TimeZone.getDefault());
        for (InvoiceWithTicket row : allInvoices) {
            if (row.invoice != null) {
                totals.add(row.invoice.getCreatedAt(), row.invoice.getFinalTotal());
            }
        }

        binding.tvPeriodSummary.setText(getString(
                R.string.invoice_period_summary,
                selectedDays,
                totals.invoiceCount(),
                UiFormatters.formatCurrency(totals.total())
        ));

        if (totals.invoiceCount() == 0) {
            binding.lineChartRevenue.clear();
            binding.lineChartRevenue.invalidate();
            return;
        }

        List<Entry> entries = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<Long> dayStarts = new ArrayList<>();
        for (int i = 0; i < totals.size(); i++) {
            entries.add(new Entry(i, (float) totals.value(i)));
            labels.add(UiFormatters.formatShortDate(totals.dayStart(i)));
            dayStarts.add(totals.dayStart(i));
        }

        LineDataSet dataSet = new LineDataSet(entries, getString(R.string.invoice_value));
        dataSet.setMode(LineDataSet.Mode.CUBIC_BEZIER);
        dataSet.setCubicIntensity(0.2f);
        dataSet.setColor(0xFF658C26);
        dataSet.setLineWidth(2.4f);
        dataSet.setDrawCircles(true);
        dataSet.setCircleColor(0xFF658C26);
        dataSet.setCircleHoleColor(0xFFFFFFFF);
        dataSet.setDrawCircleHole(true);
        dataSet.setCircleRadius(4.2f);
        dataSet.setCircleHoleRadius(2.2f);
        dataSet.setDrawValues(false);
        dataSet.setHighLightColor(0xFF658C26);
        dataSet.enableDashedHighlightLine(8f, 6f, 0f);
        dataSet.setDrawFilled(true);
        android.graphics.drawable.GradientDrawable fillDrawable = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x38658C26, 0x05658C26}
        );
        dataSet.setFillDrawable(fillDrawable);

        LineData lineData = new LineData(dataSet);
        binding.lineChartRevenue.getXAxis().setValueFormatter(new IndexAxisValueFormatter(labels));
        binding.lineChartRevenue.getXAxis().setLabelCount(selectedDays <= 7 ? 7 : 6);
        binding.lineChartRevenue.setMarker(new RevenueMarkerView(requireContext(), dayStarts));
        binding.lineChartRevenue.setData(lineData);
        binding.lineChartRevenue.animateX(350);
        binding.lineChartRevenue.invalidate();
    }

    private static final class RevenueMarkerView extends MarkerView {
        private final TextView tvDate;
        private final TextView tvRevenue;
        private final TextView tvProfit;
        private final List<Long> dayStarts;
        private final java.text.SimpleDateFormat df =
                new java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault());

        RevenueMarkerView(android.content.Context context, List<Long> dayStarts) {
            super(context, R.layout.view_revenue_marker);
            this.dayStarts = dayStarts;
            tvDate = findViewById(R.id.tvMarkerDate);
            tvRevenue = findViewById(R.id.tvMarkerRevenue);
            tvProfit = findViewById(R.id.tvMarkerProfit);
        }

        @Override
        public void refreshContent(Entry e, Highlight highlight) {
            int idx = Math.round(e.getX());
            if (idx >= 0 && idx < dayStarts.size()) {
                tvDate.setText(df.format(new java.util.Date(dayStarts.get(idx))));
            }
            double rev = e.getY();
            double profit = rev * 0.60;
            tvRevenue.setText("Doanh thu: " + UiFormatters.formatCurrency(rev));
            tvProfit.setText("Lợi nhuận: " + UiFormatters.formatCurrency(profit));
            super.refreshContent(e, highlight);
        }

        @Override
        public MPPointF getOffset() {
            return new MPPointF(-(getWidth() / 2f), -getHeight() - 12f);
        }
    }

    private void renderOperationsAndPie(List<TicketWithDetails> tickets) {
        if (binding == null) return;
        List<TicketWithDetails> list = tickets != null ? tickets : Collections.emptyList();

        int total = 0;
        int active = 0;
        int waiting = 0;
        int ready = 0;
        int receivedOrDiag = 0;
        int approvedOrRepairing = 0;
        int delivered = 0;
        int closedNegative = 0;

        for (TicketWithDetails row : list) {
            if (row.ticket == null) continue;
            total++;
            String status = row.ticket.getStatus();
            if (TicketSearch.isActive(status)) active++;

            if (Constants.TICKET_RECEIVED.equals(status) || Constants.TICKET_DIAGNOSING.equals(status)) {
                receivedOrDiag++;
            } else if (Constants.TICKET_WAITING_APPROVAL.equals(status)) {
                waiting++;
            } else if (Constants.TICKET_APPROVED.equals(status) || Constants.TICKET_REPAIRING.equals(status)) {
                approvedOrRepairing++;
            } else if (Constants.TICKET_COMPLETED.equals(status)) {
                ready++;
            } else if (Constants.TICKET_DELIVERED.equals(status)) {
                delivered++;
            } else {
                closedNegative++;
            }
        }

        binding.tvMgrKpiTotalActive.setText(String.valueOf(active));
        binding.tvMgrKpiTotalLabel.setText("/ " + total + " phiếu");
        String pctText = total > 0
                ? String.format(java.util.Locale.ROOT, "%.1f%% tổng phiếu", (active * 100.0) / total)
                : "0% tổng phiếu";
        binding.tvMgrKpiTotalPct.setText(pctText);
        binding.tvMgrKpiWaiting.setText(String.valueOf(waiting));
        binding.tvMgrKpiReady.setText(String.valueOf(ready));
        binding.tvOperationsSummary.setText(getString(R.string.operations_summary, total, active, waiting, ready));

        binding.containerPieLegend.removeAllViews();
        if (total == 0) {
            binding.pieChartStatus.clear();
            binding.pieChartStatus.invalidate();
            return;
        }

        List<PieEntry> entries = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        StringBuilder breakdown = new StringBuilder();

        addPieSliceHex(entries, colors, breakdown, "Tiếp nhận & chẩn đoán", receivedOrDiag, 0xFF658C26);
        addPieSliceHex(entries, colors, breakdown, "Chờ duyệt báo giá", waiting, 0xFFC88A1E);
        addPieSliceHex(entries, colors, breakdown, "Đã duyệt & đang sửa", approvedOrRepairing, 0xFF4D7C8A);
        addPieSliceHex(entries, colors, breakdown, "Sửa xong · Chờ giao", ready, 0xFF0F8B6D);
        addPieSliceHex(entries, colors, breakdown, "Đã bàn giao", delivered, 0xFF374151);
        addPieSliceHex(entries, colors, breakdown, "Từ chối / Đã hủy", closedNegative, 0xFFC2412D);

        PieDataSet dataSet = new PieDataSet(entries, "");
        dataSet.setColors(colors);
        dataSet.setSliceSpace(3f);
        dataSet.setDrawValues(false);

        binding.pieChartStatus.setCenterText(total + "\nTổng phiếu");
        binding.pieChartStatus.setData(new PieData(dataSet));
        binding.pieChartStatus.animateY(350);
        binding.pieChartStatus.invalidate();
    }

    private void addPieSliceHex(
            List<PieEntry> entries,
            List<Integer> colors,
            StringBuilder breakdown,
            String label,
            int count,
            int colorHex
    ) {
        if (count <= 0) return;
        entries.add(new PieEntry(count, label));
        colors.add(colorHex);

        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);

        View dot = new View(requireContext());
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotLp.setMarginEnd(dp(8));
        dot.setLayoutParams(dotLp);
        android.graphics.drawable.GradientDrawable dotBg = new android.graphics.drawable.GradientDrawable();
        dotBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dotBg.setColor(colorHex);
        dot.setBackground(dotBg);

        TextView tvLabel = new TextView(requireContext());
        tvLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvLabel.setText(label);
        tvLabel.setTextColor(0xFF4B5246);
        tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvLabel.setMaxLines(1);
        tvLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);

        TextView tvCount = new TextView(requireContext());
        tvCount.setText(String.valueOf(count));
        tvCount.setTextColor(0xFF181A17);
        tvCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvCount.setTypeface(null, Typeface.BOLD);

        row.addView(dot);
        row.addView(tvLabel);
        row.addView(tvCount);
        binding.containerPieLegend.addView(row);
    }

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
