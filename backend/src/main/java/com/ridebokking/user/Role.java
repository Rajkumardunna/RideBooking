package com.ridebokking.user;

public enum Role {
    CUSTOMER,
    DRIVER,          // only after driver verification is approved
    OPERATOR,        // bus operator staff; staff role (OWNER/MANAGER/...) is in operator_staff
    SUPER_ADMIN,
    CITY_ADMIN,      // limited to cities in admin_city_scopes
    SUPPORT_ADMIN
}
