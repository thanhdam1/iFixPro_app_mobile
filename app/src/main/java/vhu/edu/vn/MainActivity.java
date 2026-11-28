package vhu.edu.vn;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import java.util.ArrayList;
import java.util.List;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import vhu.edu.vn.data.local.entity.UserEntity;
import vhu.edu.vn.data.repository.UserRepository;
import vhu.edu.vn.databinding.ActivityMainBinding;
import vhu.edu.vn.databinding.ViewAccountSheetBinding;
import vhu.edu.vn.ui.auth.LoginActivity;
import vhu.edu.vn.ui.customer.CustomerHomeFragment;
import vhu.edu.vn.ui.manager.InventoryManagementActivity;
import vhu.edu.vn.ui.manager.ManagerHomeFragment;
import vhu.edu.vn.ui.manager.UserManagementActivity;
import vhu.edu.vn.ui.receptionist.CreateTicketActivity;
import vhu.edu.vn.ui.receptionist.ReceptionistHomeFragment;
import vhu.edu.vn.ui.technician.QRScannerActivity;
import vhu.edu.vn.ui.technician.TechnicianHomeFragment;
import vhu.edu.vn.utils.Constants;
import vhu.edu.vn.utils.SessionManager;
import vhu.edu.vn.utils.UiFormatters;

public class MainActivity extends AppCompatActivity {
    private ActivityMainBinding binding;
    private SessionManager sessionManager;
    private UserRepository userRepository;
    private UserEntity currentUser;
    private final List<ImageView> navTabIcons = new ArrayList<>();
    private int activeTabIndex = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SessionManager(this);
        userRepository = new UserRepository(this);

        if (!sessionManager.isLoggedIn()) {
            redirectExpiredSession(false);
            return;
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainLayout, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.appBarLayout.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            int extraBottom = Math.round(16 * getResources().getDisplayMetrics().density);
            ViewGroup.MarginLayoutParams lp =
                    (ViewGroup.MarginLayoutParams) binding.bottomNavCard.getLayoutParams();
            lp.bottomMargin = systemBars.bottom + extraBottom;
            binding.bottomNavCard.setLayoutParams(lp);
            if (binding.bottomNavCard.getVisibility() == View.GONE) {
                binding.fragmentContainer.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
            } else {
                int navSpace = Math.round(86 * getResources().getDisplayMetrics().density) + systemBars.bottom;
                binding.fragmentContainer.setPadding(systemBars.left, 0, systemBars.right, navSpace);
            }
            return insets;
        });

        String role = sessionManager.getRole();
        String fullName = sessionManager.getFullName();

        binding.topAppBar.setTitle(R.string.app_name);
        binding.topAppBar.setSubtitle(UiFormatters.roleDisplayName(this, role) + " · " + fullName);
        binding.topAppBar.inflateMenu(R.menu.menu_main_top);

        setupRoleNavigation(role);
        verifySessionWithDatabase();

        binding.topAppBar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_account) {
                showAccountBottomSheet();
                return true;
            }
            return false;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding != null && binding.bottomNavCard.getVisibility() == View.VISIBLE && !navTabIcons.isEmpty()) {
            selectNavTab(0, true);
        }
    }

    private void verifySessionWithDatabase() {
        int userId = sessionManager.getUserId();
        userRepository.verifyUserExists(userId, new UserRepository.DataCallback<UserEntity>() {
            @Override
            public void onSuccess(UserEntity user) {
                currentUser = user;
                if (binding != null) {
                    binding.topAppBar.setSubtitle(
                            UiFormatters.roleDisplayName(MainActivity.this, user.getRole()) + " · " + user.getFullName()
                    );
                }
            }

            @Override
            public void onError(String message) {
                redirectExpiredSession(true);
            }
        });
    }

    private void setupRoleNavigation(String role) {
        navTabIcons.clear();
        binding.navTabsContainer.removeAllViews();

        if (Constants.ROLE_CUSTOMER.equals(role)) {
            binding.bottomNavCard.setVisibility(View.GONE);
            loadFragment(new CustomerHomeFragment());
            return;
        }

        binding.bottomNavCard.setVisibility(View.VISIBLE);
        if (Constants.ROLE_MANAGER.equals(role)) {
            loadFragment(new ManagerHomeFragment());
            addNavTab(0, R.drawable.ic_dashboard, "Tổng quan", null);
            addNavTab(1, R.drawable.ic_inventory, "Kho linh kiện",
                    new Intent(this, InventoryManagementActivity.class));
            addNavTab(2, R.drawable.ic_users, "Nhân sự",
                    new Intent(this, UserManagementActivity.class));
        } else if (Constants.ROLE_RECEPTIONIST.equals(role)) {
            loadFragment(new ReceptionistHomeFragment());
            addNavTab(0, R.drawable.ic_dashboard, "Trang chủ", null);
            addNavTab(1, R.drawable.ic_add, "Tạo phiếu",
                    new Intent(this, CreateTicketActivity.class));
        } else if (Constants.ROLE_TECHNICIAN.equals(role)) {
            loadFragment(new TechnicianHomeFragment());
            addNavTab(0, R.drawable.ic_dashboard, "Công việc", null);
            addNavTab(1, R.drawable.ic_qr_scan, "Quét QR",
                    new Intent(this, QRScannerActivity.class));
        } else {
            redirectExpiredSession(true);
            return;
        }

        binding.bottomNavFrame.post(() -> {
            if (binding == null || navTabIcons.isEmpty()) return;
            int innerWidth = binding.navTabsContainer.getWidth();
            if (innerWidth > 0) {
                ViewGroup.LayoutParams pillLp = binding.navSlidingPill.getLayoutParams();
                pillLp.width = innerWidth / navTabIcons.size();
                binding.navSlidingPill.setLayoutParams(pillLp);
                selectNavTab(activeTabIndex, false);
            }
        });
    }

    private void addNavTab(int index, int iconRes, String contentDesc, Intent targetActivity) {
        ImageView icon = new ImageView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        icon.setLayoutParams(lp);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        icon.setPadding(pad, pad, pad, pad);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setImageResource(iconRes);
        icon.setContentDescription(contentDesc);
        icon.setOnClickListener(v -> {
            selectNavTab(index, true);
            if (targetActivity != null) {
                v.postDelayed(() -> {
                    if (!isFinishing()) {
                        startActivity(targetActivity);
                    }
                }, 140);
            }
        });
        navTabIcons.add(icon);
        binding.navTabsContainer.addView(icon);
    }

    private void selectNavTab(int index, boolean animate) {
        if (binding == null || navTabIcons.isEmpty() || index < 0 || index >= navTabIcons.size()) return;
        activeTabIndex = index;
        for (int i = 0; i < navTabIcons.size(); i++) {
            navTabIcons.get(i).setColorFilter(i == index ? 0xFFFFFFFF : 0xFF4B5246);
        }
        int innerWidth = binding.navTabsContainer.getWidth();
        if (innerWidth <= 0) return;
        float tabWidth = (float) innerWidth / navTabIcons.size();
        float targetX = index * tabWidth;
        if (animate) {
            ObjectAnimator anim = ObjectAnimator.ofFloat(binding.navSlidingPill, "translationX", targetX);
            anim.setDuration(260);
            anim.setInterpolator(new OvershootInterpolator(1.1f));
            anim.start();
        } else {
            binding.navSlidingPill.setTranslationX(targetX);
        }
    }

    private void showAccountBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        ViewAccountSheetBinding sheetBinding = ViewAccountSheetBinding.inflate(getLayoutInflater());
        dialog.setContentView(sheetBinding.getRoot());

        String fullName = currentUser != null ? currentUser.getFullName() : sessionManager.getFullName();
        String username = currentUser != null ? currentUser.getUsername() : sessionManager.getUsername();
        String phone = currentUser != null && currentUser.getPhone() != null && !currentUser.getPhone().isEmpty()
                ? currentUser.getPhone()
                : "Chưa cập nhật";
        String role = currentUser != null ? currentUser.getRole() : sessionManager.getRole();

        sheetBinding.tvAccountInitials.setText(UiFormatters.initials(fullName));
        sheetBinding.tvAccountName.setText(fullName);
        sheetBinding.tvAccountRole.setText(UiFormatters.roleDisplayName(this, role));
        sheetBinding.tvAccountUsername.setText("@" + username);
        sheetBinding.tvAccountPhone.setText(phone);

        sheetBinding.btnSheetLogout.setOnClickListener(v -> {
            dialog.dismiss();
            confirmLogout();
        });

        dialog.show();
    }

    private void confirmLogout() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.confirm_logout_title)
                .setMessage(R.string.confirm_logout_body)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_logout, (d, w) -> {
                    sessionManager.logoutUser();
                    Intent intent = new Intent(this, LoginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                })
                .show();
    }

    private void loadFragment(Fragment fragment) {
        if (getSupportFragmentManager().findFragmentById(R.id.fragmentContainer) != null) return;
        getSupportFragmentManager()
                .beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }

    private void redirectExpiredSession(boolean showExpiredBanner) {
        sessionManager.logoutUser();
        Intent intent = new Intent(this, LoginActivity.class);
        if (showExpiredBanner) {
            intent.putExtra(LoginActivity.EXTRA_SESSION_EXPIRED, true);
        }
        startActivity(intent);
        finish();
    }
}
