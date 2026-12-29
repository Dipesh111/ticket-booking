package com.ticketbooking.booking;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface CouponRepository extends JpaRepository<Coupon, String> {
    /** One statement, so two people cannot both take the last use. Returns 0 when the coupon has run out. */
    @Modifying
    @Query("update Coupon c set c.used = c.used + 1 where c.code = :code and (c.usageLimit is null or c.used < c.usageLimit)")
    int use(String code);
}
