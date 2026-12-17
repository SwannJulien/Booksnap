package net.booksnap.domain.demo.api;

import java.util.List;

import net.booksnap.domain.demo.DemoProperties;
import net.booksnap.domain.demo.api.dto.DemoAccountResponse;
import net.booksnap.domain.demo.api.dto.DemoModeResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/v1/demo-mode")
public class DemoModeController {

    private final DemoProperties demoProperties;

    public DemoModeController(DemoProperties demoProperties) {
        this.demoProperties = demoProperties;
    }

    /**
     * Read before anyone signs in. Outside demo mode the configured accounts are never
     * looked at: an instance that is not a demo gives away no credentials, whatever its
     * configuration holds.
     */
    @GetMapping
    public DemoModeResponse getDemoMode() {
        if (!demoProperties.enabled()) {
            return new DemoModeResponse(false, List.of());
        }
        return new DemoModeResponse(true, demoProperties.accounts().stream()
                .map(DemoAccountResponse::from)
                .toList());
    }
}
