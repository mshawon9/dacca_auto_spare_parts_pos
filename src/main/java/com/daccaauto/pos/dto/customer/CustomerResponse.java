package com.daccaauto.pos.dto.customer;

public record CustomerResponse(
    Long id,
    String name,
    String contactPerson,
    String phone,
    String email,
    String address,
    String trnNumber,
    boolean active,
    boolean alwaysCredit,
    Integer defaultCreditDays,
    com.daccaauto.pos.entity.VatMode defaultVatMode
) {
    public CustomerResponse(Long id, String name, String contactPerson, String phone, String email, String address,
                            String trnNumber, boolean active, boolean alwaysCredit, Integer defaultCreditDays) {
        this(id, name, contactPerson, phone, email, address, trnNumber, active, alwaysCredit, defaultCreditDays, com.daccaauto.pos.entity.VatMode.INCLUSIVE);
    }
}
