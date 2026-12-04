package Feat.FeatureMe.Repository;

import java.util.List;
import java.util.Optional;

import Feat.FeatureMe.Entity.User;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

public interface UserRepository extends MongoRepository<User, String> {
    
        
        
    Optional<User> findByUserName(String userName);
    
    Page<User> findByUserNameContainingIgnoreCase(String userName, Pageable pageable);
    /* Exists queries for fast uniqueness checks */
    boolean existsByUserName(String userName);
    boolean existsByEmail(String email);
    Optional<User> findByEmail(String email);


    List<User> findByUserNameIn(List<String> usernames);
    
    Optional<User> findByStripeCustomerId(String stripeCustomerId);
    
    Optional<User> findByAppleOriginalTransactionId(String appleOriginalTransactionId);

    Optional<User> findByAppleId(String appleId);

    Optional<User> findByGoogleId(String googleId);
    

    // Single-field updates (saving a whole user undoes changes made meanwhile)
    @Query("{ '_id': ?0 }")
    @Update("{ '$set': { 'password': ?1, 'noPassword': false } }")
    long setPassword(String id, String passwordHash);

    @Query("{ '_id': ?0 }")
    @Update("{ '$set': { 'emailConfirmed': true } }")
    long confirmEmail(String id);

    @Query("{ '_id': ?0, 'stripeCustomerId': null }")
    @Update("{ '$set': { 'stripeCustomerId': ?1 } }")
    long setStripeCustomerIdIfMissing(String id, String customerId);

    @Query("{ '_id': ?0 }")
    @Update("{ '$set': { 'appleId': ?1, 'appleClientId': ?2 } }")
    long linkApple(String id, String appleId, String clientId);

    @Query("{ '_id': ?0 }")
    @Update("{ '$set': { 'appleRefreshToken': ?1 } }")
    long setAppleRefreshToken(String id, String refreshToken);

    @Query("{ '_id': ?0 }")
    @Update("{ '$unset': { 'appleId': '', 'appleRefreshToken': '', 'appleClientId': '' } }")
    long unlinkApple(String id);

    @Query("{ '_id': ?0 }")
    @Update("{ '$set': { 'googleId': ?1 } }")
    long linkGoogle(String id, String googleId);

    @Query("{ '_id': ?0 }")
    @Update("{ '$unset': { 'googleId': '' } }")
    long unlinkGoogle(String id);
}
