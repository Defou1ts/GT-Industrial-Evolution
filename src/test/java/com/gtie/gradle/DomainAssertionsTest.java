package com.gtie.gradle;

import org.junit.Test;

import com.gtie.domain.IndustrialNetworkTest;
import com.gtie.domain.MilestoneLedgerTest;

public class DomainAssertionsTest {

    @Test
    public void industrialNetwork() {
        IndustrialNetworkTest.main(new String[0]);
    }

    @Test
    public void milestoneLedger() {
        MilestoneLedgerTest.main(new String[0]);
    }
}
