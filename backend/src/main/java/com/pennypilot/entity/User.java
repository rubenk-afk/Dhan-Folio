package com.pennypilot.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Column;

@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(unique = true)
    private String email;

    @Column(name = "verified_phone", unique = true, length = 16)
    private String verifiedPhone;

    @Column(name = "google_subject", unique = true)
    private String googleSubject;

    @Column(name = "supabase_issuer", length = 255)
    private String supabaseIssuer;

    @Column(name = "supabase_subject", length = 36)
    private String supabaseSubject;

    public String getSupabaseIssuer() { return supabaseIssuer; }
    public String getSupabaseSubject() { return supabaseSubject; }

    public void bindSupabase(String issuer, String subject) {
        this.supabaseIssuer = issuer;
        this.supabaseSubject = subject;
    }

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(nullable=false)
    private boolean onboarded;
    @Column(name="ledger_currency", nullable=false, length=3)
    private String ledgerCurrency = "INR";
    @Column(name="reimbursement_mode", nullable=false, length=16)
    private String reimbursementMode = "CASH_BASED";
    @Column(name="hide_balances", nullable=false)
    private boolean hideBalances;

    public boolean isOnboarded() { return onboarded; }
    public String getLedgerCurrency() { return ledgerCurrency; }
    public String getReimbursementMode() { return reimbursementMode; }
    public boolean isHideBalances() { return hideBalances; }
    public void completeSetup(String currency) {
        ledgerCurrency = currency;
        onboarded = true;
    }
    public void preferences(String mode, boolean hide) {
        reimbursementMode = mode;
        hideBalances = hide;
    }

    public User() {
    }

    public User(String name, String email, String passwordHash) {
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public static User forVerifiedPhone(String name, String phone) {
        User user = new User();
        user.name = name;
        user.verifiedPhone = phone;
        return user;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }
    public String getVerifiedPhone() { return verifiedPhone; }
    public void setVerifiedPhone(String phone) { verifiedPhone = phone; }
    public String getGoogleSubject() { return googleSubject; }
    public void setGoogleSubject(String subject) { googleSubject = subject; }
}
