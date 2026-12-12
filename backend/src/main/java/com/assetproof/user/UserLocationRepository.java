package com.assetproof.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface UserLocationRepository extends JpaRepository<UserLocation, UserLocation.Key> {

    @Query("select ul.locationId from UserLocation ul where ul.userId = :userId")
    List<UUID> findLocationIdsByUserId(@Param("userId") UUID userId);

    List<UserLocation> findByUserIdIn(Collection<UUID> userIds);

    boolean existsByUserIdAndLocationId(UUID userId, UUID locationId);

    @Modifying
    @Query("delete from UserLocation ul where ul.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
