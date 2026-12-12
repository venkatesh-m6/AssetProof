package com.assetproof.mcp;

import com.assetproof.asset.Asset;
import com.assetproof.asset.AssetHistoryService;
import com.assetproof.asset.AssetService;
import com.assetproof.common.ApiException;
import com.assetproof.common.ApiResponse;
import com.assetproof.dashboard.DashboardService;
import com.assetproof.inspection.InspectionResult;
import com.assetproof.location.LocationService;
import com.assetproof.maintenance.FrequencyType;
import com.assetproof.maintenance.MaintenanceSchedule;
import com.assetproof.maintenance.ScheduleService;
import com.assetproof.organisation.OrganisationClock;
import com.assetproof.user.UserService;
import com.assetproof.workorder.Priority;
import com.assetproof.workorder.WorkOrderDtos;
import com.assetproof.workorder.WorkOrderService;
import com.assetproof.workorder.WorkOrderStatus;
import com.assetproof.workorder.WorkType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The MCP tools exposed to Claude (FR-020, SRS 11.1). Every tool runs as the authenticated
 * connected user and calls the same services as the REST API, so validation, permissions,
 * business rules and audit logging are identical (BR-023). Organisation and user identity
 * are never taken from tool arguments.
 */
@Component
public class McpToolRegistry {

    private final Map<String, McpTool> tools = new LinkedHashMap<>();
    private final ObjectMapper mapper;
    private final Validator validator;

    public McpToolRegistry(ObjectMapper mapper, Validator validator, AssetService assets,
                           AssetHistoryService history, ScheduleService schedules, WorkOrderService workOrders,
                           DashboardService dashboard, LocationService locations, UserService users,
                           OrganisationClock clock) {
        this.mapper = mapper;
        this.validator = validator;

        // ------------------------------------------------------------ assets
        register(new McpTool("create_asset", "Register equipment",
                "Register a new piece of equipment (asset) at a location. Requires Admin, or Manager for that "
                        + "location. Use list_locations first to find the location ID. Asset codes must be unique.",
                JsonSchema.object()
                        .string("name", "Asset name, e.g. 'Diesel generator'", true)
                        .string("assetCode", "Unique asset code within the organisation, e.g. 'GEN-001'", true)
                        .string("category", "Category, e.g. 'Power', 'HVAC', 'Fitness'", true)
                        .uuid("locationId", "Location ID (from list_locations)", true)
                        .string("manufacturer", "Manufacturer", false)
                        .string("model", "Model", false)
                        .string("serialNumber", "Serial number", false)
                        .date("installationDate", "Installation date", false)
                        .date("purchaseDate", "Purchase date", false)
                        .date("warrantyEndDate", "Warranty end date", false)
                        .string("supplier", "Supplier", false)
                        .string("description", "Free-text description", false)
                        .build(), false,
                (me, a) -> {
                    AssetService.AssetRequest req = new AssetService.AssetRequest(uuid(a, "locationId", true),
                            text(a, "assetCode", true), text(a, "name", true), text(a, "category", true),
                            text(a, "manufacturer", false), text(a, "model", false), text(a, "serialNumber", false),
                            date(a, "installationDate", false), date(a, "purchaseDate", false),
                            date(a, "warrantyEndDate", false), text(a, "supplier", false),
                            text(a, "description", false));
                    validate(req);
                    return assets.create(me, req);
                }));

        register(new McpTool("get_asset", "Retrieve one asset",
                "Get the details of one asset by its ID.",
                JsonSchema.object().uuid("assetId", "Asset ID", true).build(), true,
                (me, a) -> assets.get(me, uuid(a, "assetId", true))));

        register(new McpTool("list_assets", "List permitted assets",
                "List assets the user may see, optionally filtered by location, category, status or a search "
                        + "term matching name, code or serial number.",
                JsonSchema.object()
                        .uuid("locationId", "Only assets at this location", false)
                        .string("category", "Only this category", false)
                        .enumeration("status", "Only this status", false, Asset.Status.values())
                        .string("search", "Text to match against name, asset code or serial number", false)
                        .paging().build(), true,
                (me, a) -> assets.list(me, uuid(a, "locationId", false), text(a, "category", false),
                        enumValue(a, "status", Asset.Status.class), text(a, "search", false),
                        integer(a, "page"), integer(a, "size"))));

        register(new McpTool("update_asset", "Update asset details",
                "Update an asset. Only the fields you pass are changed. To retire, deactivate or reactivate "
                        + "an asset pass 'status' (RETIRED pauses its maintenance schedules; history is kept).",
                JsonSchema.object()
                        .uuid("assetId", "Asset ID", true)
                        .string("name", "New name", false)
                        .string("assetCode", "New asset code", false)
                        .string("category", "New category", false)
                        .uuid("locationId", "Move to this location", false)
                        .string("manufacturer", "Manufacturer", false)
                        .string("model", "Model", false)
                        .string("serialNumber", "Serial number", false)
                        .date("installationDate", "Installation date", false)
                        .date("purchaseDate", "Purchase date", false)
                        .date("warrantyEndDate", "Warranty end date", false)
                        .string("supplier", "Supplier", false)
                        .string("description", "Description", false)
                        .enumeration("status", "Change status: ACTIVE, DEACTIVATED or RETIRED", false,
                                Asset.Status.values())
                        .string("statusReason", "Reason for the status change", false)
                        .build(), false,
                (me, a) -> {
                    UUID id = uuid(a, "assetId", true);
                    AssetService.AssetResponse current = assets.get(me, id);
                    boolean fieldUpdate = hasAny(a, "name", "assetCode", "category", "locationId", "manufacturer",
                            "model", "serialNumber", "installationDate", "purchaseDate", "warrantyEndDate",
                            "supplier", "description");
                    AssetService.AssetResponse result = current;
                    if (fieldUpdate) {
                        AssetService.AssetRequest req = new AssetService.AssetRequest(
                                orDefault(uuid(a, "locationId", false), current.locationId()),
                                orDefault(text(a, "assetCode", false), current.assetCode()),
                                orDefault(text(a, "name", false), current.name()),
                                orDefault(text(a, "category", false), current.category()),
                                a.has("manufacturer") ? text(a, "manufacturer", false) : current.manufacturer(),
                                a.has("model") ? text(a, "model", false) : current.model(),
                                a.has("serialNumber") ? text(a, "serialNumber", false) : current.serialNumber(),
                                a.has("installationDate") ? date(a, "installationDate", false) : current.installationDate(),
                                a.has("purchaseDate") ? date(a, "purchaseDate", false) : current.purchaseDate(),
                                a.has("warrantyEndDate") ? date(a, "warrantyEndDate", false) : current.warrantyEndDate(),
                                a.has("supplier") ? text(a, "supplier", false) : current.supplier(),
                                a.has("description") ? text(a, "description", false) : current.description());
                        validate(req);
                        result = assets.update(me, id, req);
                    }
                    Asset.Status status = enumValue(a, "status", Asset.Status.class);
                    if (status != null && status != result.status()) {
                        result = assets.changeStatus(me, id, status, text(a, "statusReason", false));
                    }
                    if (!fieldUpdate && status == null) {
                        throw ApiException.validation("Pass at least one field to change");
                    }
                    return result;
                }));

        register(new McpTool("get_asset_history", "Retrieve asset history",
                "Get the service history of an asset, newest first: maintenance and inspection work, repairs, "
                        + "submissions, reviews, reopening, status changes and schedule changes.",
                JsonSchema.object().uuid("assetId", "Asset ID", true).paging().build(), true,
                (me, a) -> history.history(me, uuid(a, "assetId", true), integer(a, "page"), integer(a, "size"))));

        // ------------------------------------------------------------ schedules
        Map<String, Object> checklistItemSchema = JsonSchema.object()
                .string("description", "Checklist item text", true)
                .bool("required", "Whether a result must be recorded before submission (default true)", false)
                .asItems();

        register(new McpTool("create_maintenance_schedule", "Create a recurring schedule",
                "Create a recurring maintenance or inspection schedule for an asset. Work orders are generated "
                        + "automatically when each occurrence becomes due. Frequency: DAILY (every N days), WEEKLY "
                        + "(every N weeks), MONTHLY (every N months) or CUSTOM_DAYS (every N days). Inspection "
                        + "schedules need checklist items.",
                JsonSchema.object()
                        .uuid("assetId", "Asset ID", true)
                        .string("name", "Schedule name, e.g. 'Monthly generator service'", true)
                        .enumeration("frequencyType", "Recurrence type", true, FrequencyType.values())
                        .integer("interval", "Repeat every N units (default 1)", false, 1, 3650)
                        .date("startDate", "First occurrence date", true)
                        .string("description", "Work instructions", false)
                        .enumeration("workType", "Type of work generated (default PREVENTIVE_MAINTENANCE)", false,
                                WorkType.PREVENTIVE_MAINTENANCE, WorkType.INSPECTION)
                        .enumeration("priority", "Priority of generated work (default MEDIUM)", false, Priority.values())
                        .array("checklistItems", "Checklist for inspection schedules", false, checklistItemSchema)
                        .uuid("defaultAssigneeId", "Technician to assign generated work to automatically", false)
                        .build(), false,
                (me, a) -> {
                    ScheduleService.ScheduleRequest req = new ScheduleService.ScheduleRequest(uuid(a, "assetId", true),
                            text(a, "name", true), text(a, "description", false),
                            enumValue(a, "workType", WorkType.class), enumValue(a, "priority", Priority.class),
                            required(enumValue(a, "frequencyType", FrequencyType.class), "frequencyType"),
                            integer(a, "interval"), date(a, "startDate", true),
                            scheduleChecklist(a), uuid(a, "defaultAssigneeId", false));
                    validate(req);
                    return schedules.create(me, req);
                }));

        register(new McpTool("list_schedules", "List maintenance schedules",
                "List maintenance schedules, optionally for one asset or location, or by status.",
                JsonSchema.object()
                        .uuid("assetId", "Only schedules for this asset", false)
                        .uuid("locationId", "Only schedules at this location", false)
                        .enumeration("status", "ACTIVE or PAUSED", false, MaintenanceSchedule.Status.values())
                        .paging().build(), true,
                (me, a) -> schedules.list(me, uuid(a, "assetId", false), uuid(a, "locationId", false),
                        enumValue(a, "status", MaintenanceSchedule.Status.class), integer(a, "page"),
                        integer(a, "size"))));

        // ------------------------------------------------------------ work queries
        register(new McpTool("list_due_work", "Retrieve due work",
                "List outstanding work orders that are due today or earlier, or within the next N days if "
                        + "'withinDays' is given. Technicians see only their own work.",
                JsonSchema.object()
                        .integer("withinDays", "Include work due in the next N days (default 0 = due today or overdue)",
                                false, 0, 90)
                        .uuid("locationId", "Only this location", false)
                        .uuid("technicianId", "Only work assigned to this technician", false)
                        .paging().build(), true,
                (me, a) -> {
                    Integer within = integer(a, "withinDays");
                    LocalDate to = clock.today(me.organisationId()).plusDays(within == null ? 0 : within);
                    return workOrders.list(me, new WorkOrderService.ListFilter(WorkOrderStatus.ACTIVE,
                            uuid(a, "locationId", false), null, uuid(a, "technicianId", false), null, null, null,
                            null, null, to, null), integer(a, "page"), integer(a, "size"), null);
                }));

        register(new McpTool("list_overdue_work", "Retrieve overdue work",
                "List overdue work orders (past their due date and not yet submitted, completed or cancelled).",
                JsonSchema.object()
                        .uuid("locationId", "Only this location", false)
                        .uuid("technicianId", "Only work assigned to this technician", false)
                        .paging().build(), true,
                (me, a) -> workOrders.list(me, new WorkOrderService.ListFilter(null, uuid(a, "locationId", false),
                        null, uuid(a, "technicianId", false), null, null, null, true, null, null, null),
                        integer(a, "page"), integer(a, "size"), null)));

        register(new McpTool("list_work_orders", "List work orders",
                "Search work orders by status, asset, location, technician, type or text.",
                JsonSchema.object()
                        .array("statuses", "Only these statuses", false,
                                Map.of("type", "string", "enum", names(WorkOrderStatus.values())))
                        .uuid("assetId", "Only this asset", false)
                        .uuid("locationId", "Only this location", false)
                        .uuid("technicianId", "Only work assigned to this technician", false)
                        .enumeration("workType", "Only this work type", false, WorkType.values())
                        .string("search", "Text in the title, or a work-order number such as WO-1001", false)
                        .paging().build(), true,
                (me, a) -> workOrders.list(me, new WorkOrderService.ListFilter(statuses(a),
                        uuid(a, "locationId", false), uuid(a, "assetId", false), uuid(a, "technicianId", false),
                        enumValue(a, "workType", WorkType.class), null, null, null, null, null,
                        text(a, "search", false)), integer(a, "page"), integer(a, "size"), null)));

        register(new McpTool("get_work_order", "Retrieve one work order",
                "Get a work order with its checklist and results, notes, submissions, reviews, related repairs, "
                        + "timeline and the actions the user can take now.",
                JsonSchema.object().uuid("workOrderId", "Work order ID", true).build(), true,
                (me, a) -> workOrders.detail(me, uuid(a, "workOrderId", true))));

        register(new McpTool("list_pending_review", "Submitted work awaiting review",
                "List work submitted by technicians that is waiting for a manager's review.",
                JsonSchema.object().uuid("locationId", "Only this location", false).paging().build(), true,
                (me, a) -> dashboard.pendingReview(me, uuid(a, "locationId", false), integer(a, "page"),
                        integer(a, "size"))));

        register(new McpTool("get_dashboard_summary", "Dashboard summary",
                "Counts of active assets, assets needing attention, open, assigned, in-progress, submitted, "
                        + "overdue and upcoming work for the user's permitted locations.",
                JsonSchema.object().uuid("locationId", "Only this location", false).build(), true,
                (me, a) -> dashboard.summary(me, uuid(a, "locationId", false))));

        // ------------------------------------------------------------ work actions
        register(new McpTool("create_work_order", "Create a work order",
                "Create a manual work order for an asset. Work types: PREVENTIVE_MAINTENANCE, INSPECTION, REPAIR, "
                        + "CORRECTIVE_MAINTENANCE. Inspections need checklist items. Requires Admin or Manager.",
                JsonSchema.object()
                        .uuid("assetId", "Asset ID", true)
                        .enumeration("workType", "Work type", true, WorkType.values())
                        .string("title", "Short title", true)
                        .string("description", "Work instructions", false)
                        .enumeration("priority", "Priority", true, Priority.values())
                        .date("dueDate", "Due date", true)
                        .uuid("technicianId", "Assign to this technician immediately", false)
                        .array("checklistItems", "Checklist items (inspections)", false, checklistItemSchema)
                        .build(), false,
                (me, a) -> {
                    WorkOrderDtos.CreateRequest req = new WorkOrderDtos.CreateRequest(uuid(a, "assetId", true),
                            required(enumValue(a, "workType", WorkType.class), "workType"), text(a, "title", true),
                            text(a, "description", false), required(enumValue(a, "priority", Priority.class), "priority"),
                            date(a, "dueDate", true), uuid(a, "technicianId", false), workOrderChecklist(a));
                    validate(req);
                    return workOrders.create(me, req);
                }));

        register(new McpTool("assign_work_order", "Assign a technician",
                "Assign or reassign a work order to an active technician authorised for its location. "
                        + "Use list_technicians to find technicians.",
                JsonSchema.object()
                        .uuid("workOrderId", "Work order ID", true)
                        .uuid("technicianId", "Technician user ID", true)
                        .build(), false,
                (me, a) -> workOrders.assign(me, uuid(a, "workOrderId", true), uuid(a, "technicianId", true))));

        register(new McpTool("start_work_order", "Start or resume work",
                "Start assigned work, or resume work that is on hold. Moves the work order to IN_PROGRESS.",
                JsonSchema.object().uuid("workOrderId", "Work order ID", true).build(), false,
                (me, a) -> workOrders.start(me, uuid(a, "workOrderId", true))));

        register(new McpTool("update_work_order", "Update permitted work details",
                "Update a work order. Managers can change title, description, priority and due date. "
                        + "The assigned technician or a manager can add a progress note or put work on hold.",
                JsonSchema.object()
                        .uuid("workOrderId", "Work order ID", true)
                        .string("title", "New title (managers)", false)
                        .string("description", "New description (managers)", false)
                        .enumeration("priority", "New priority (managers)", false, Priority.values())
                        .date("dueDate", "New due date (managers)", false)
                        .string("progressNote", "Add a progress note", false)
                        .string("holdReason", "Put in-progress work on hold with this reason", false)
                        .build(), false,
                (me, a) -> {
                    UUID id = uuid(a, "workOrderId", true);
                    Map<String, Object> result = new LinkedHashMap<>();
                    boolean any = false;
                    if (hasAny(a, "title", "description", "priority", "dueDate")) {
                        WorkOrderDtos.WorkOrderResponse current = workOrders.detail(me, id).workOrder();
                        WorkOrderDtos.UpdateRequest req = new WorkOrderDtos.UpdateRequest(
                                orDefault(text(a, "title", false), current.title()),
                                a.has("description") ? text(a, "description", false) : current.description(),
                                orDefault(enumValue(a, "priority", Priority.class), current.priority()),
                                orDefault(date(a, "dueDate", false), current.dueDate()));
                        validate(req);
                        result.put("workOrder", workOrders.update(me, id, req));
                        any = true;
                    }
                    String note = text(a, "progressNote", false);
                    if (note != null) {
                        result.put("note", workOrders.addNote(me, id, note));
                        any = true;
                    }
                    String hold = text(a, "holdReason", false);
                    if (hold != null) {
                        result.put("workOrder", workOrders.hold(me, id, hold));
                        any = true;
                    }
                    if (!any) {
                        throw ApiException.validation("Pass at least one field to change");
                    }
                    return result;
                }));

        Map<String, Object> resultSchema = JsonSchema.object()
                .uuid("checklistItemId", "Checklist item ID (from get_work_order)", true)
                .enumeration("result", "PASS, FAIL or NOT_APPLICABLE", true, InspectionResult.Value.values())
                .string("notes", "Notes (required for FAIL)", false)
                .asItems();

        register(new McpTool("record_inspection_results", "Record inspection results",
                "Record checklist results on an in-progress inspection. A FAIL needs a note. Failed results "
                        + "stay in the inspection history.",
                JsonSchema.object()
                        .uuid("workOrderId", "Work order ID", true)
                        .array("results", "Results to record", true, resultSchema)
                        .build(), false,
                (me, a) -> workOrders.recordResults(me, uuid(a, "workOrderId", true), results(a, true)).checklist()));

        register(new McpTool("submit_work_order", "Submit technician completion",
                "Submit finished work for manager review. Completion notes are required and every required "
                        + "checklist item must have a result (results can be passed here too). Technicians cannot "
                        + "close work themselves.",
                JsonSchema.object()
                        .uuid("workOrderId", "Work order ID", true)
                        .string("completionNotes", "What was done", true)
                        .array("checklistResults", "Checklist results to record before submitting", false, resultSchema)
                        .build(), false,
                (me, a) -> {
                    WorkOrderDtos.SubmitRequest req = new WorkOrderDtos.SubmitRequest(text(a, "completionNotes", true),
                            results(a, false));
                    validate(req);
                    return workOrders.submit(me, uuid(a, "workOrderId", true), req);
                }));

        register(new McpTool("review_work_order", "Approve or return submitted work",
                "Review submitted work. APPROVE closes it as COMPLETED; RETURN sends it back to the technician "
                        + "and requires comments explaining what to correct. Requires Admin or Manager.",
                JsonSchema.object()
                        .uuid("workOrderId", "Work order ID", true)
                        .enumeration("decision", "APPROVE or RETURN", true, WorkOrderDtos.ReviewAction.values())
                        .string("comments", "Review comments (required for RETURN)", false)
                        .build(), false,
                (me, a) -> workOrders.review(me, uuid(a, "workOrderId", true), new WorkOrderDtos.ReviewRequest(
                        required(enumValue(a, "decision", WorkOrderDtos.ReviewAction.class), "decision"),
                        text(a, "comments", false)))));

        register(new McpTool("create_repair_work_order", "Raise a repair from a failed inspection",
                "Create a separate repair work order linked to an inspection that has a failed result. "
                        + "Requires Admin or Manager.",
                JsonSchema.object()
                        .uuid("inspectionWorkOrderId", "The failed inspection's work order ID", true)
                        .string("title", "Title (defaults to a generated one)", false)
                        .string("description", "Description (defaults to the failed items)", false)
                        .enumeration("priority", "Priority (default HIGH)", false, Priority.values())
                        .date("dueDate", "Due date (default 3 days from today)", false)
                        .uuid("technicianId", "Assign to this technician", false)
                        .build(), false,
                (me, a) -> workOrders.createRepair(me, uuid(a, "inspectionWorkOrderId", true),
                        new WorkOrderDtos.RepairRequest(text(a, "title", false), text(a, "description", false),
                                enumValue(a, "priority", Priority.class), date(a, "dueDate", false),
                                uuid(a, "technicianId", false)))));

        // ------------------------------------------------------------ reference data
        register(new McpTool("list_locations", "List permitted locations",
                "List the locations the user can access, with their IDs.",
                JsonSchema.object().build(), true,
                (me, a) -> locations.list(me)));

        register(new McpTool("list_technicians", "List technicians for a location",
                "List active technicians authorised for a location (for assigning work). Requires Admin or Manager.",
                JsonSchema.object().uuid("locationId", "Location ID", true).build(), true,
                (me, a) -> users.techniciansForLocation(me, uuid(a, "locationId", true))));
    }

    public List<McpTool> all() {
        return List.copyOf(tools.values());
    }

    public McpTool get(String name) {
        return tools.get(name);
    }

    private void register(McpTool tool) {
        tools.put(tool.name(), tool);
    }

    // ------------------------------------------------------------ argument helpers

    private <T> void validate(T request) {
        Set<ConstraintViolation<T>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            List<ApiResponse.ApiError.Detail> details = violations.stream()
                    .map(v -> new ApiResponse.ApiError.Detail(v.getPropertyPath().toString(), v.getMessage()))
                    .toList();
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Invalid arguments: " + details.stream()
                    .map(d -> d.field() + " " + d.message()).reduce((x, y) -> x + "; " + y).orElse(""), details);
        }
    }

    private static String text(JsonNode args, String field, boolean isRequired) {
        JsonNode n = args.get(field);
        if (n == null || n.isNull() || (n.isTextual() && n.asText().isBlank())) {
            if (isRequired) throw ApiException.validation("'" + field + "' is required");
            return null;
        }
        if (!n.isValueNode()) throw ApiException.validation("'" + field + "' must be a string");
        return n.asText().trim();
    }

    private static UUID uuid(JsonNode args, String field, boolean isRequired) {
        String s = text(args, field, isRequired);
        if (s == null) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            throw ApiException.validation("'" + field + "' must be a valid ID (UUID)");
        }
    }

    private static LocalDate date(JsonNode args, String field, boolean isRequired) {
        String s = text(args, field, isRequired);
        if (s == null) return null;
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw ApiException.validation("'" + field + "' must be a date in YYYY-MM-DD format");
        }
    }

    private static Integer integer(JsonNode args, String field) {
        JsonNode n = args.get(field);
        if (n == null || n.isNull()) return null;
        if (n.canConvertToInt() && (n.isIntegralNumber() || n.isTextual() && n.asText().matches("-?\\d+"))) {
            return n.isTextual() ? Integer.parseInt(n.asText()) : n.asInt();
        }
        throw ApiException.validation("'" + field + "' must be an integer");
    }

    private static <E extends Enum<E>> E enumValue(JsonNode args, String field, Class<E> type) {
        String s = text(args, field, false);
        if (s == null) return null;
        try {
            return Enum.valueOf(type, s.toUpperCase().replace(' ', '_').replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw ApiException.validation("'" + field + "' must be one of " + List.of(names(type.getEnumConstants())));
        }
    }

    private static <T> T required(T value, String field) {
        if (value == null) throw ApiException.validation("'" + field + "' is required");
        return value;
    }

    private static <T> T orDefault(T value, T fallback) {
        return value == null ? fallback : value;
    }

    private static boolean hasAny(JsonNode args, String... fields) {
        for (String f : fields) {
            if (args.has(f) && !args.get(f).isNull()) return true;
        }
        return false;
    }

    private static String[] names(Enum<?>[] values) {
        String[] out = new String[values.length];
        for (int i = 0; i < values.length; i++) out[i] = values[i].name();
        return out;
    }

    private List<WorkOrderStatus> statuses(JsonNode args) {
        JsonNode n = args.get("statuses");
        if (n == null || n.isNull()) return null;
        if (!n.isArray()) throw ApiException.validation("'statuses' must be an array");
        List<WorkOrderStatus> list = new ArrayList<>();
        for (JsonNode item : n) {
            ObjectNode wrapper = mapper.createObjectNode();
            wrapper.set("s", item);
            list.add(enumValue(wrapper, "s", WorkOrderStatus.class));
        }
        return list;
    }

    private List<ScheduleService.ChecklistItemInput> scheduleChecklist(JsonNode args) {
        return checklist(args).stream()
                .map(i -> new ScheduleService.ChecklistItemInput(i.description(), i.required())).toList();
    }

    private List<WorkOrderDtos.ChecklistItemInput> workOrderChecklist(JsonNode args) {
        return checklist(args);
    }

    private List<WorkOrderDtos.ChecklistItemInput> checklist(JsonNode args) {
        JsonNode n = args.get("checklistItems");
        if (n == null || n.isNull()) return Collections.emptyList();
        if (!n.isArray()) throw ApiException.validation("'checklistItems' must be an array");
        List<WorkOrderDtos.ChecklistItemInput> items = new ArrayList<>();
        for (JsonNode item : n) {
            if (item.isTextual()) {
                items.add(new WorkOrderDtos.ChecklistItemInput(item.asText(), true));
            } else if (item.isObject()) {
                JsonNode req = item.get("required");
                items.add(new WorkOrderDtos.ChecklistItemInput(text(item, "description", true),
                        req == null || req.isNull() ? Boolean.TRUE : req.asBoolean(true)));
            } else {
                throw ApiException.validation("Each checklist item must be a string or an object");
            }
        }
        return items;
    }

    private List<WorkOrderDtos.ResultInput> results(JsonNode args, boolean isRequired) {
        String field = args.has("results") ? "results" : "checklistResults";
        JsonNode n = args.get(field);
        if (n == null || n.isNull()) {
            if (isRequired) throw ApiException.validation("'results' is required");
            return null;
        }
        if (!n.isArray()) throw ApiException.validation("'" + field + "' must be an array");
        List<WorkOrderDtos.ResultInput> list = new ArrayList<>();
        for (JsonNode item : n) {
            WorkOrderDtos.ResultInput input = new WorkOrderDtos.ResultInput(uuid(item, "checklistItemId", true),
                    required(enumValue(item, "result", InspectionResult.Value.class), "result"),
                    text(item, "notes", false));
            list.add(input);
        }
        if (isRequired && list.isEmpty()) throw ApiException.validation("'results' must not be empty");
        return list;
    }
}
