package com.cleaner.root;

import android.os.ParcelFileDescriptor;
import com.cleaner.root.RootEnvInfo;

interface IRootCleanerService {
    boolean ping();
    RootEnvInfo getEnvironmentInfo();
    void streamWalk(
        int scanId,
        in String[] roots,
        in String[] excludePrefixes,
        in ParcelFileDescriptor writePipe
    );
    void cancelScan(int scanId);
}
