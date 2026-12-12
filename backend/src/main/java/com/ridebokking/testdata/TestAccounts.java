package com.ridebokking.testdata;

/**
 * TESTING ENVIRONMENT ONLY. Fixed test accounts so testers can log in at once.
 * Password for all of them: Test@12345   OTP for all of them (testing only): 123456
 * These are not real people. The production profile never creates them.
 */
public final class TestAccounts {
    private TestAccounts() {}

    public static final String PASSWORD = "Test@12345";

    public static final String SUPER_ADMIN = "9000000001";
    public static final String CITY_ADMIN_HYD = "9000000002";
    public static final String SUPPORT_ADMIN = "9000000003";
    public static final String OPERATOR_OWNER = "9000000010";
    public static final String OPERATOR_BOARDING = "9000000011";
    public static final String OPERATOR2_OWNER = "9000000012";
    public static final String CUSTOMER_MALE = "9000000020";
    public static final String CUSTOMER_FEMALE = "9000000021";
    public static final String CUSTOMER_3 = "9000000022";
    public static final String DRIVER_BIKE = "9000000030";
    public static final String DRIVER_AUTO = "9000000031";
    public static final String DRIVER_CAB = "9000000032";
    public static final String DRIVER_CARPOOL = "9000000033";
    public static final String DRIVER_PENDING = "9000000034";
}
