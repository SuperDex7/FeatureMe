package Feat.FeatureMe.Controller;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.BlockService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;

/** Blocking other accounts (see BlockService for what it does) */
@RestController
@RequestMapping("/api/blocks")
public class BlockController {

    private final BlockService blocks;
    private final UserService userService;

    public BlockController(BlockService blocks, UserService userService) {
        this.blocks = blocks;
        this.userService = userService;
    }

    private User me() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = AuthUtils.isLoggedIn(authentication)
            ? userService.findByUsernameOrEmail(authentication.getName()).orElse(null) : null;
        if (user == null) throw new SaleException(HttpStatus.UNAUTHORIZED, "Log in first.");
        return user;
    }

    /** User names you've blocked, newest first */
    @GetMapping
    public List<String> list() {
        return blocks.blockedBy(me().getUserName());
    }

    @PostMapping("/{userName}")
    public Map<String, Boolean> block(@PathVariable String userName) {
        blocks.block(me().getUserName(), userName, Instant.now());
        return Map.of("blocked", true);
    }

    @DeleteMapping("/{userName}")
    public Map<String, Boolean> unblock(@PathVariable String userName) {
        blocks.unblock(me().getUserName(), userName);
        return Map.of("blocked", false);
    }
}
