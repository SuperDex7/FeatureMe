package Feat.FeatureMe.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import Feat.FeatureMe.Entity.User;

/** Profile pictures for a set of user names, reading only those two fields */
final class ProfilePics {

    private ProfilePics() { }

    static Map<String, String> of(MongoTemplate mongoTemplate, Collection<String> userNames) {
        Map<String, String> pics = new HashMap<>();
        if (userNames.isEmpty()) return pics;
        Query query = new Query(Criteria.where("userName").in(userNames));
        query.fields().include("userName").include("profilePic");
        for (User user : mongoTemplate.find(query, User.class)) {
            pics.put(user.getUserName(), user.getProfilePic());
        }
        return pics;
    }
}
