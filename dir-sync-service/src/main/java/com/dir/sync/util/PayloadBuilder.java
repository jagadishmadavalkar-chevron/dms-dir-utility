package com.dir.sync.util;

import java.util.Iterator;

import org.json.JSONArray;
import org.json.JSONObject;

import com.dir.sync.model.BuContext;

/**
 * Builds SAP BAPI request payloads.
 * Logic is identical to the original PayloadBuilder — only the BUProperties reference
 * is replaced with the injected BuContext.
 */
public final class PayloadBuilder {

    private PayloadBuilder() {}

    public static String buildPayload(JSONObject boIdsJson, String chronicleId,
                                       BuContext ctx, String title) {
        // CHARACTERISTICVALUES — mirrors original buildCharacteristicValues()
        JSONObject charItem = new JSONObject();
        charItem.put("CLASSTYPE", ctx.classType);
        charItem.put("CLASSNAME", ctx.className);
        charItem.put("CHARNAME",  ctx.charName);
        JSONObject charValues = new JSONObject();
        charValues.put("item", charItem);

        // CLASSALLOCATIONS — mirrors original buildClassAllocations()
        JSONObject classItem = new JSONObject();
        classItem.put("CLASSTYPE", ctx.classType);
        classItem.put("CLASSNAME", ctx.className);
        JSONObject classAllocs = new JSONObject();
        classAllocs.put("item", classItem);

        // DOCUMENTDATA — mirrors original buildDocumentData("*", bu, title)
        JSONObject docData = new JSONObject();
        docData.put("DOCUMENTTYPE",    ctx.docType);
        docData.put("DOCUMENTNUMBER",  "*");
        docData.put("DOCUMENTPART",    ctx.docPart);
        docData.put("DOCUMENTVERSION", ctx.docVersion);
        docData.put("DESCRIPTION",     title);
        JSONArray docDataArr = new JSONArray();
        docDataArr.put(docData);

        // DOCUMENTFILES — mirrors original buildDocumentFiles(r_object_id, bu, title)
        JSONObject fileItem = new JSONObject();
        fileItem.put("STORAGECATEGORY", ctx.storageCategory);
        fileItem.put("WSAPPLICATION",   ctx.wsApplication);
        // docFile template uses (docBase, docBase, r_object_id) — mirrors original String.format(bu.docFile, bu.docBase, bu.docBase, r_object_id)
        String docFilePath = ctx.docFile;
        try { docFilePath = String.format(ctx.docFile, ctx.docBase, ctx.docBase, chronicleId); } catch (Exception ignored) {}
        fileItem.put("DOCFILE",         docFilePath);
        fileItem.put("DESCRIPTION",     title);
        JSONArray fileArr = new JSONArray();
        fileArr.put(fileItem);
        JSONObject docFiles = new JSONObject();
        docFiles.put("item", fileArr);

        // Assemble root — same field order as original
        JSONObject payload = new JSONObject();
        payload.put("CHARACTERISTICVALUES", charValues);
        payload.put("CLASSALLOCATIONS",     classAllocs);
        payload.put("DOCUMENTDATA",         docDataArr);
        payload.put("DOCUMENTFILES",        docFiles);
        payload.put("OBJECTLINKS",          buildObjectLinks(boIdsJson, ctx));
        return payload.toString();
    }

    public static String buildUpdatePayload(JSONObject boIdsJson, String chronicleId,
                                             BuContext ctx, String dirNumber) {
        JSONObject payload = new JSONObject();
        payload.put("DOCUMENTTYPE",    ctx.docType);
        payload.put("DOCUMENTNUMBER",  dirNumber);
        payload.put("DOCUMENTVERSION", ctx.docVersion);
        payload.put("DOCUMENTPART",    ctx.docPart);
        payload.put("OBJECTLINKS",     buildObjectLinks(boIdsJson, ctx));
        return payload.toString();
    }

    private static JSONObject buildObjectLinks(JSONObject boIdsJson, BuContext ctx) {
        JSONArray items = new JSONArray();
        Iterator<String> keys = boIdsJson.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            String val = boIdsJson.optString(key, "");
            if (val.isEmpty()) continue;

            String baseKey = key.replace("_create", "").replace("_remove", "");
            boolean isRemove = key.endsWith("_remove");

            for (String id : val.split(",")) {
                id = id.trim();
                if (id.isEmpty() || "NA".equals(id) || "0-Not Available".equals(id)) continue;

                String sapId = getSapId(id, baseKey, ctx);
                if (sapId == null || sapId.isEmpty()) continue;

                JSONObject link = new JSONObject();
                link.put("OBJECTTYPE", AppConstants.objIndex.getOrDefault(baseKey, baseKey));
                link.put("OBJECTKEY",  sapId);
                if (isRemove) {
                    link.put("DELETEVALUE", "X");
                }
                items.put(link);
            }
        }
        JSONObject result = new JSONObject();
        result.put("item", items);
        return result;
    }

    private static String getSapId(String id, String boType, BuContext ctx) {
        if (AppConstants.floc.equals(boType)) {
            String alt = ctx != null ? null : null;
            // Use alternate label if available
            // Note: flocLabelToAlternate is in PipelineState; callers must resolve before invoking
            return id; // alternate label substitution done by caller (SAPOperations/strategies)
        }
        if (AppConstants.ipln.equals(boType)) {
            // Split on "Q" and take last segment
            String[] parts = id.split(AppConstants.d2IplnSplitValue);
            return parts[parts.length - 1];
        }
        return id;
    }

    /**
     * Variant that accepts the flocLabelToAlternate map for FLOC resolution.
     */
    public static String buildPayload(JSONObject boIdsJson, String chronicleId,
                                       BuContext ctx, String title,
                                       java.util.Map<String, String> flocLabelToAlternate) {
        JSONObject resolved = resolveFloc(boIdsJson, flocLabelToAlternate);
        return buildPayload(resolved, chronicleId, ctx, title);
    }

    public static String buildUpdatePayload(JSONObject boIdsJson, String chronicleId,
                                             BuContext ctx, String dirNumber,
                                             java.util.Map<String, String> flocLabelToAlternate) {
        JSONObject resolved = resolveFloc(boIdsJson, flocLabelToAlternate);
        return buildUpdatePayload(resolved, chronicleId, ctx, dirNumber);
    }

    private static JSONObject resolveFloc(JSONObject boIdsJson, java.util.Map<String, String> map) {
        JSONObject out = new JSONObject(boIdsJson.toString());
        for (String key : out.keySet()) {
            if (!key.startsWith("FLOC")) continue;
            String val = out.optString(key, "");
            if (val.isEmpty()) continue;
            String[] ids = val.split(",");
            StringBuilder resolved = new StringBuilder();
            for (String id : ids) {
                String alt = map.getOrDefault(id.trim(), id.trim());
                if (resolved.length() > 0) resolved.append(",");
                resolved.append(alt);
            }
            out.put(key, resolved.toString());
        }
        return out;
    }

}
