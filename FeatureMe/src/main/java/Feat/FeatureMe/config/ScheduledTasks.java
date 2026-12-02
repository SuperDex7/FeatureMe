package Feat.FeatureMe.config;

import Feat.FeatureMe.Service.PasswordResetService;
import Feat.FeatureMe.Service.SellingService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class ScheduledTasks {
    
    private final PasswordResetService passwordResetService;
    private final SellingService sellingService;
    
    public ScheduledTasks(PasswordResetService passwordResetService, SellingService sellingService) {
        this.passwordResetService = passwordResetService;
        this.sellingService = sellingService;
    }
    
    /**
     * Clean up expired password reset codes every hour
     * Runs at the top of every hour
     */
    @Scheduled(fixedRate = 3600000) // 1 hour in milliseconds
    public void cleanupExpiredPasswordResetCodes() {
        try {
            passwordResetService.cleanupExpiredCodes();
            System.out.println("Cleaned up expired password reset codes");
        } catch (Exception e) {
            System.err.println("Error cleaning up expired password reset codes: " + e.getMessage());
        }
    }

    /** Pays creators for sales whose hold is over, every hour */
    @Scheduled(initialDelay = 300000, fixedDelay = 3600000)
    public void payCreators() {
        try {
            sellingService.payDueShares(Instant.now());
        } catch (Exception e) {
            System.err.println("Error paying creators: " + e.getMessage());
        }
    }
}
