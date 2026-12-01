package net.kdt.pojavlaunch.profiles;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.ExpandableListView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import net.kdt.pojavlaunch.JMinecraftVersionList;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.tasks.AsyncVersionList;

public class VersionSelectorDialog {

    public static void open(
            Context context,
            boolean hideCustomVersions,
            VersionSelectorListener listener
    ) {
        JMinecraftVersionList versionList =
                (JMinecraftVersionList) ExtraCore.getValue(
                        ExtraConstants.RELEASE_TABLE
                );

        if (versionList != null && versionList.versions != null
                && versionList.versions.length > 0) {
            showDialog(context, hideCustomVersions, listener, versionList);
            return;
        }

        Toast.makeText(
                context,
                "Loading Minecraft versions...",
                Toast.LENGTH_SHORT
        ).show();

        new AsyncVersionList().getVersionList(versions -> {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (versions == null || versions.versions == null
                        || versions.versions.length == 0) {
                    Toast.makeText(
                            context,
                            "Could not load Minecraft versions. Check your internet connection.",
                            Toast.LENGTH_LONG
                    ).show();
                    return;
                }

                ExtraCore.setValue(ExtraConstants.RELEASE_TABLE, versions);

                showDialog(
                        context,
                        hideCustomVersions,
                        listener,
                        versions
                );
            });
        }, false);
    }

    private static void showDialog(
            Context context,
            boolean hideCustomVersions,
            VersionSelectorListener listener,
            JMinecraftVersionList versionList
    ) {
        AlertDialog.Builder builder =
                new AlertDialog.Builder(context);

        ExpandableListView listView =
                new ExpandableListView(context);

        VersionListAdapter adapter = new VersionListAdapter(
                versionList.versions,
                hideCustomVersions,
                context
        );

        listView.setAdapter(adapter);
        builder.setTitle("Select Minecraft Version");
        builder.setView(listView);

        AlertDialog dialog = builder.create();

        listView.setOnChildClickListener(
                (parent, view, groupPosition, childPosition, id) -> {
                    String version = adapter.getChild(
                            groupPosition,
                            childPosition
                    );

                    listener.onVersionSelected(
                            version,
                            adapter.isSnapshotSelected(groupPosition)
                    );

                    dialog.dismiss();
                    return true;
                }
        );

        dialog.show();
    }
}
