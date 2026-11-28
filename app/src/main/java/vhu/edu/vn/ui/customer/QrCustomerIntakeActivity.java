package vhu.edu.vn.ui.customer;

import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import vhu.edu.vn.R;
import vhu.edu.vn.databinding.ActivityQrCustomerIntakeBinding;

/**
 * Host activity for the unauthenticated Customer QR Portal.
 * Embeds {@link CustomerHomeFragment} so intake, tracking, quote approval,
 * and feedback share a single implementation.
 */
public class QrCustomerIntakeActivity extends AppCompatActivity {
    private ActivityQrCustomerIntakeBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityQrCustomerIntakeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.qrIntakeRoot, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        binding.btnMenuPortal.setOnClickListener(v -> finish());

        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.customerPortalContainer, new CustomerHomeFragment())
                    .commit();
        }
    }
}
