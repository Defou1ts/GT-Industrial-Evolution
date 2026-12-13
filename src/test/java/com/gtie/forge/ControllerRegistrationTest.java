package com.gtie.forge;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import org.junit.Test;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;

public final class ControllerRegistrationTest {

    @Test
    public void idAvoidsReservedRangesAndKnownMachines() {
        int id = MTEIndustrialController.ID;
        assertTrue(id > 2048 && id < GregTechAPI.MAXIMUM_METATILE_IDS);
        assertFalse(id >= 4096 && id <= 6099);
        for (MetaTileEntityIDs entry : MetaTileEntityIDs.values()) {
            assertNotEquals(entry.name(), entry.ID, id);
        }
    }

    @Test
    public void machineNameIsLocalized() throws Exception {
        String key = "gt.blockmachines." + MTEIndustrialController.NAME + ".name";
        for (String locale : new String[] { "en_US", "ru_RU", "de_DE" }) {
            Properties names = new Properties();
            try (InputStream stream = getClass().getResourceAsStream("/assets/gtie/lang/" + locale + ".lang")) {
                assertNotNull(locale, stream);
                names.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
            assertFalse(
                locale,
                names.getProperty(key, "")
                    .trim()
                    .isEmpty());
        }
    }
}
