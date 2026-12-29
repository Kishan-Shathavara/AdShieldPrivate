package com.kishan.adshield.data

/**
 * Curated list of well-known Indian UPI, banking, and payment apps that commonly perform
 * VPN, Accessibility, or telemetry checks and work more reliably when bypassed.
 */
object BankingApps {

    val KNOWN_PACKAGES: Set<String> = setOf(
        // UPI & Wallets
        "com.dreamplug.androidapp",                          // CRED
        "com.phonepe.app",                                   // PhonePe
        "com.google.android.apps.nbu.paisa.user",            // Google Pay (India)
        "net.one97.paytm",                                   // Paytm
        "in.org.npci.upiapp",                                // BHIM
        "in.amazon.mShop.android.shopping",                  // Amazon / Amazon Pay
        "com.naviapp",                                       // Navi
        "club.slice",                                        // slice
        "money.jupiter",                                     // Jupiter
        "com.epifi.paisa",                                   // Fi Money
        "com.mobikwik_new",                                  // MobiKwik
        "com.freecharge.android",                            // Freecharge
        "com.myairtelapp",                                   // Airtel Thanks / Payments Bank
        "com.jio.myjio",                                     // MyJio / JioPay
        "com.bharatpe.app",                                  // BharatPe
        "com.groww.app",                                     // Groww
        "com.nextbillion.groww",                             // Groww (alt package)
        "com.zerodha.kite3",                                 // Zerodha Kite
        "com.angelbroking.android",                          // Angel One
        // Major Indian Banks
        "com.csam.icici.bank.imobile",                       // ICICI iMobile Pay
        "com.sbi.lotusintouch",                              // YONO SBI
        "com.sbi.SBIFreedomPlus",                            // YONO Lite SBI
        "com.snapwork.hdfc",                                 // HDFC Bank MobileBanking
        "com.hdfcbank.payzapp",                              // HDFC PayZapp
        "com.axis.mobile",                                   // Axis Mobile
        "com.msf.kbank.mobile",                              // Kotak811 / Kotak Mobile
        "com.kotak.bank.mobile",                             // Kotak Mobile Banking
        "com.Version1",                                      // PNB One
        "com.bankofbaroda.mconnect",                         // bob World
        "com.fss.indus",                                     // IndusMobile
        "com.canarabank.mobility",                           // Canara ai1
        "com.infrasoft.uboi",                                // Vyom (Union Bank)
        "com.fedmobile",                                     // FedMobile
        "com.idfcfirstbank.optimus",                         // IDFC FIRST Bank
        "com.yesbank",                                       // iris by YES Bank
        "com.rblbank.mobank",                                // RBL MoBank
        "com.ausmallfinancebank.amb",                        // AU 0101
        "com.bandhanbank.mobile",                            // mBandhan
        "com.dbs.in.digitalbank",                            // digibank India
        // Government / Identity
        "com.digilocker.android",                            // DigiLocker
        "in.gov.umang.negd.g2c",                             // UMANG
        "com.nic.mparivahan",                                // NextGen mParivahan
        // Global
        "com.paypal.android.p2pmobile"                       // PayPal
    )

    /** Returns only those known banking/UPI packages that are present in [installedPackages]. */
    fun findInstalled(installedPackages: Set<String>): Set<String> =
        KNOWN_PACKAGES.intersect(installedPackages)
}
