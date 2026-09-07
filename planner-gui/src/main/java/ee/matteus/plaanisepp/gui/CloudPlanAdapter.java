package ee.matteus.plaanisepp.gui;

import java.io.IOException;
import java.io.InputStream;

/** Minimal download-only boundary for the later cloud provider implementation. */
@FunctionalInterface
interface CloudPlanAdapter {
    InputStream download(CloudPlanRevision revision) throws IOException;
}
