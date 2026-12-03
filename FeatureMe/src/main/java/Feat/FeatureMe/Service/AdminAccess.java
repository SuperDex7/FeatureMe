package Feat.FeatureMe.Service;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import Feat.FeatureMe.Entity.User;

/**
 * Who can use the admin page: the user ids in ADMIN_USER_IDS (comma
 * separated). A server setting rather than a role, so nothing stored in the
 * database (or rewritten by subscriptions) can make someone an admin.
 */
@Component
public class AdminAccess {

    private final Set<String> adminIds;

    public AdminAccess(@Value("${admin.user-ids:}") String adminIds) {
        this.adminIds = Arrays.stream(adminIds.split(","))
            .map(String::trim)
            .filter(id -> !id.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAdmin(User user) {
        return user != null && user.getId() != null && adminIds.contains(user.getId());
    }

    /** Everyone else gets "not found", so the admin pages don't show they exist */
    public void require(User user) {
        if (!isAdmin(user)) throw new SaleException(HttpStatus.NOT_FOUND, "Not found.");
    }
}
