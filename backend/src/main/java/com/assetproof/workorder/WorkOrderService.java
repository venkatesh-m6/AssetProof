package com.assetproof.workorder;

import com.assetproof.asset.Asset;
import com.assetproof.asset.AssetService;
import com.assetproof.audit.AuditController;
import com.assetproof.audit.AuditLogRepository;
import com.assetproof.audit.AuditService;
import com.assetproof.common.ApiException;
import com.assetproof.common.PageResponse;
import com.assetproof.inspection.ChecklistItem;
import com.assetproof.inspection.ChecklistItemRepository;
import com.assetproof.inspection.InspectionResult;
import com.assetproof.inspection.InspectionResultRepository;
import com.assetproof.organisation.OrganisationClock;
import com.assetproof.security.AccessPolicy;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.user.Role;
import com.assetproof.user.User;
import com.assetproof.user.UserLocationRepository;
import com.assetproof.user.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Work-order creation, assignment, execution, submission, review and lifecycle
 * (FR-008 to FR-015). Every state change is validated against {@link WorkOrderStatus}
 * and audited. Shared by the REST API and the MCP tools (BR-023).
 */
@Service
public class WorkOrderService {

    public static final String ACTION_EDIT = "EDIT";
    public static final String ACTION_ASSIGN = "ASSIGN";
    public static final String ACTION_START = "START";
    public static final String ACTION_HOLD = "HOLD";
    public static final String ACTION_ADD_NOTE = "ADD_NOTE";
    public static final String ACTION_RECORD_RESULTS = "RECORD_RESULTS";
    public static final String ACTION_SUBMIT = "SUBMIT";
    public static final String ACTION_REVIEW = "REVIEW";
    public static final String ACTION_REOPEN = "REOPEN";
    public static final String ACTION_CANCEL = "CANCEL";
    public static final String ACTION_CREATE_REPAIR = "CREATE_REPAIR";

    private final WorkOrderRepository workOrders;
    private final WorkOrderNoteRepository notes;
    private final WorkOrderSubmissionRepository submissions;
    private final WorkOrderReviewRepository reviews;
    private final ChecklistItemRepository checklistItems;
    private final InspectionResultRepository inspectionResults;
    private final AssetService assetService;
    private final UserRepository users;
    private final UserLocationRepository userLocations;
    private final AuditLogRepository auditLogs;
    private final AuditController.AuditViews auditViews;
    private final WorkOrderViews views;
    private final OrganisationClock clock;
    private final AccessPolicy access;
    private final AuditService audit;

    public WorkOrderService(WorkOrderRepository workOrders, WorkOrderNoteRepository notes,
                            WorkOrderSubmissionRepository submissions, WorkOrderReviewRepository reviews,
                            ChecklistItemRepository checklistItems, InspectionResultRepository inspectionResults,
                            AssetService assetService, UserRepository users, UserLocationRepository userLocations,
                            AuditLogRepository auditLogs, AuditController.AuditViews auditViews, WorkOrderViews views,
                            OrganisationClock clock, AccessPolicy access, AuditService audit) {
        this.workOrders = workOrders;
        this.notes = notes;
        this.submissions = submissions;
        this.reviews = reviews;
        this.checklistItems = checklistItems;
        this.inspectionResults = inspectionResults;
        this.assetService = assetService;
        this.users = users;
        this.userLocations = userLocations;
        this.auditLogs = auditLogs;
        this.auditViews = auditViews;
        this.views = views;
        this.clock = clock;
        this.access = access;
        this.audit = audit;
    }

    public record ListFilter(Collection<WorkOrderStatus> statuses, UUID locationId, UUID assetId, UUID assignedTo,
                             WorkType workType, Priority priority, WorkOrder.Source source, Boolean overdue,
                             LocalDate dueFrom, LocalDate dueTo, String search) {
        public static ListFilter empty() {
            return new ListFilter(null, null, null, null, null, null, null, null, null, null, null);
        }
    }

    // ---------------------------------------------------------------- creation

    @Transactional
    public WorkOrderDtos.WorkOrderResponse create(AuthenticatedUser me, WorkOrderDtos.CreateRequest req) {
        Asset asset = assetService.load(me, req.assetId());
        access.requireManagerForLocation(me, asset.getLocationId());
        WorkOrder wo = buildManual(me, asset, req.workType(), req.title(), req.description(), req.priority(),
                req.dueDate(), null);
        List<WorkOrderDtos.ChecklistItemInput> checklist = req.checklistItems() == null ? List.of() : req.checklistItems();
        if (req.workType() == WorkType.INSPECTION && checklist.isEmpty()) {
            throw ApiException.validation("Inspection work orders need at least one checklist item");
        }
        if (req.assignedTo() != null) {
            validateTechnician(me, req.assignedTo(), asset.getLocationId());
            wo.setAssignedTo(req.assignedTo());
            wo.setStatus(WorkOrderStatus.ASSIGNED);
        }
        wo = workOrders.saveAndFlush(wo);
        addChecklistItems(me, wo, checklist, 0);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("workOrderNumber", wo.getWorkOrderNumber());
        summary.put("workType", wo.getWorkType().name());
        summary.put("title", wo.getTitle());
        summary.put("priority", wo.getPriority().name());
        summary.put("dueDate", wo.getDueDate().toString());
        summary.put("checklistItems", checklist.size());
        if (wo.getAssignedTo() != null) summary.put("assignedTo", wo.getAssignedTo().toString());
        audit.record("WORK_ORDER_CREATED", "WORK_ORDER", wo.getId(), wo.getAssetId(), summary);
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    /** Creates a separate repair work order after a failed inspection (FR-012, BR-014). */
    @Transactional
    public WorkOrderDtos.WorkOrderResponse createRepair(AuthenticatedUser me, UUID inspectionId,
                                                        WorkOrderDtos.RepairRequest req) {
        WorkOrder inspection = load(me, inspectionId);
        access.requireManagerForLocation(me, inspection.getLocationId());
        if (inspection.getWorkType() != WorkType.INSPECTION) {
            throw ApiException.validation("Repair work orders can only be raised from an inspection");
        }
        if (!hasFailure(inspection)) {
            throw ApiException.validation("This inspection has no failed result");
        }
        Asset asset = assetService.load(me, inspection.getAssetId());
        List<ChecklistItem> failedItems = failedItems(inspection);
        String defaultTitle = "Repair: " + asset.getName() + " (from WO-" + inspection.getWorkOrderNumber() + ")";
        String defaultDescription = failedItems.isEmpty() ? "Raised from failed inspection."
                : "Failed checklist items:\n" + failedItems.stream().map(i -> "- " + i.getDescription())
                .collect(Collectors.joining("\n"));
        LocalDate due = req == null || req.dueDate() == null ? today(me).plusDays(3) : req.dueDate();
        WorkOrder repair = buildManual(me, asset, WorkType.REPAIR,
                req == null || isBlank(req.title()) ? truncate(defaultTitle, 200) : req.title(),
                req == null || isBlank(req.description()) ? defaultDescription : req.description(),
                req == null || req.priority() == null ? Priority.HIGH : req.priority(), due, inspection.getId());
        if (req != null && req.assignedTo() != null) {
            validateTechnician(me, req.assignedTo(), asset.getLocationId());
            repair.setAssignedTo(req.assignedTo());
            repair.setStatus(WorkOrderStatus.ASSIGNED);
        }
        repair = workOrders.saveAndFlush(repair);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("workOrderNumber", repair.getWorkOrderNumber());
        summary.put("workType", WorkType.REPAIR.name());
        summary.put("originWorkOrderId", inspection.getId().toString());
        summary.put("originWorkOrderNumber", inspection.getWorkOrderNumber());
        summary.put("priority", repair.getPriority().name());
        summary.put("dueDate", repair.getDueDate().toString());
        audit.record("REPAIR_WORK_ORDER_CREATED", "WORK_ORDER", repair.getId(), repair.getAssetId(), summary);
        audit.record("REPAIR_RAISED_FROM_INSPECTION", "WORK_ORDER", inspection.getId(), inspection.getAssetId(),
                Map.of("repairWorkOrderId", repair.getId().toString(),
                        "repairWorkOrderNumber", repair.getWorkOrderNumber()));
        return views.toResponse(me.organisationId(), repair, today(me));
    }

    private WorkOrder buildManual(AuthenticatedUser me, Asset asset, WorkType type, String title, String description,
                                  Priority priority, LocalDate dueDate, UUID originId) {
        if (asset.getStatus() != Asset.Status.ACTIVE) {
            throw ApiException.validation("Work orders can only be created for active assets");
        }
        validateDueDate(me, dueDate);
        WorkOrder wo = new WorkOrder();
        wo.setOrganisationId(me.organisationId());
        wo.setWorkOrderNumber(workOrders.nextWorkOrderNumber());
        wo.setLocationId(asset.getLocationId());
        wo.setAssetId(asset.getId());
        wo.setSource(WorkOrder.Source.MANUAL);
        wo.setWorkType(type);
        wo.setTitle(title.trim());
        wo.setDescription(isBlank(description) ? null : description.trim());
        wo.setPriority(priority);
        wo.setDueDate(dueDate);
        wo.setStatus(WorkOrderStatus.OPEN);
        wo.setCreatedBy(me.userId());
        wo.setOriginWorkOrderId(originId);
        return wo;
    }

    /** Adds checklist items to an inspection before it is submitted (Admin/Manager). */
    @Transactional
    public WorkOrderDtos.WorkOrderDetail addChecklistItems(AuthenticatedUser me, UUID id,
                                                           List<WorkOrderDtos.ChecklistItemInput> items) {
        WorkOrder wo = load(me, id);
        access.requireManagerForLocation(me, wo.getLocationId());
        if (wo.getWorkType() != WorkType.INSPECTION) {
            throw ApiException.validation("Checklist items apply to inspection work orders only");
        }
        if (!WorkOrderStatus.ACTIVE.contains(wo.getStatus())) {
            throw ApiException.invalidTransition("Checklist items can only be added before submission");
        }
        int start = (int) checklistItems.countByWorkOrderId(wo.getId());
        addChecklistItems(me, wo, items, start);
        audit.record("CHECKLIST_ITEMS_ADDED", "WORK_ORDER", wo.getId(), wo.getAssetId(),
                Map.of("count", items.size()));
        return detail(me, id);
    }

    private void addChecklistItems(AuthenticatedUser me, WorkOrder wo, List<WorkOrderDtos.ChecklistItemInput> items,
                                   int startOrder) {
        int order = startOrder;
        for (WorkOrderDtos.ChecklistItemInput input : items) {
            ChecklistItem item = new ChecklistItem();
            item.setId(UUID.randomUUID());
            item.setOrganisationId(me.organisationId());
            item.setWorkOrderId(wo.getId());
            item.setDescription(input.description().trim());
            item.setRequired(input.required() == null || input.required());
            item.setSortOrder(order++);
            checklistItems.save(item);
        }
    }

    // ---------------------------------------------------------------- queries

    @Transactional(readOnly = true)
    public PageResponse<WorkOrderDtos.WorkOrderResponse> list(AuthenticatedUser me, ListFilter f, Integer page,
                                                              Integer size, String sort) {
        AccessPolicy.LocationScope scope = access.scopeOf(me);
        Collection<UUID> locationFilter = scope.effectiveFilter(f.locationId());
        if (locationFilter != null && locationFilter.isEmpty()) {
            return PageResponse.of(List.of(), page == null ? 0 : page, size == null ? 20 : size, 0);
        }
        LocalDate today = today(me);
        UUID forcedAssignee = me.role() == Role.TECHNICIAN ? me.userId() : null;
        String pattern = isBlank(f.search()) ? null : "%" + f.search().trim().toLowerCase() + "%";
        Long numberSearch = parseNumber(f.search());
        Specification<WorkOrder> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("organisationId"), me.organisationId()));
            if (locationFilter != null) p.add(root.get("locationId").in(locationFilter));
            if (forcedAssignee != null) p.add(cb.equal(root.get("assignedTo"), forcedAssignee));
            if (f.assignedTo() != null) p.add(cb.equal(root.get("assignedTo"), f.assignedTo()));
            if (f.assetId() != null) p.add(cb.equal(root.get("assetId"), f.assetId()));
            if (f.workType() != null) p.add(cb.equal(root.get("workType"), f.workType()));
            if (f.priority() != null) p.add(cb.equal(root.get("priority"), f.priority()));
            if (f.source() != null) p.add(cb.equal(root.get("source"), f.source()));
            if (f.statuses() != null && !f.statuses().isEmpty()) p.add(root.get("status").in(f.statuses()));
            if (f.dueFrom() != null) p.add(cb.greaterThanOrEqualTo(root.<LocalDate>get("dueDate"), f.dueFrom()));
            if (f.dueTo() != null) p.add(cb.lessThanOrEqualTo(root.<LocalDate>get("dueDate"), f.dueTo()));
            if (Boolean.TRUE.equals(f.overdue())) {
                p.add(root.get("status").in(WorkOrderStatus.ACTIVE));
                p.add(cb.lessThan(root.<LocalDate>get("dueDate"), today));
            } else if (Boolean.FALSE.equals(f.overdue())) {
                p.add(cb.or(cb.not(root.get("status").in(WorkOrderStatus.ACTIVE)),
                        cb.greaterThanOrEqualTo(root.<LocalDate>get("dueDate"), today)));
            }
            if (pattern != null) {
                Predicate text = cb.like(cb.lower(root.<String>get("title")), pattern);
                p.add(numberSearch == null ? text : cb.or(text, cb.equal(root.get("workOrderNumber"), numberSearch)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        Sort order = switch (sort == null ? "" : sort) {
            case "newest" -> Sort.by(Sort.Direction.DESC, "createdAt");
            case "updated" -> Sort.by(Sort.Direction.DESC, "updatedAt");
            default -> Sort.by("dueDate").and(Sort.by(Sort.Direction.DESC, "createdAt"));
        };
        Page<WorkOrder> result = workOrders.findAll(spec, PageResponse.pageable(page, size, order));
        return new PageResponse<>(views.toResponses(me.organisationId(), result.getContent(), today),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public WorkOrderDtos.WorkOrderDetail detail(AuthenticatedUser me, UUID id) {
        WorkOrder wo = loadForView(me, id);
        LocalDate today = today(me);
        List<ChecklistItem> items = checklistItems.findByWorkOrderIdOrderBySortOrderAsc(wo.getId());
        Map<UUID, InspectionResult> results = items.isEmpty() ? Map.of()
                : inspectionResults.findByChecklistItemIdIn(items.stream().map(ChecklistItem::getId).toList())
                .stream().collect(Collectors.toMap(InspectionResult::getChecklistItemId, Function.identity()));
        List<WorkOrderRecords.Note> noteList = notes.findByWorkOrderIdOrderByCreatedAtAsc(wo.getId());
        List<WorkOrderRecords.Submission> submissionList = submissions.findByWorkOrderIdOrderBySubmittedAtAsc(wo.getId());
        List<WorkOrderRecords.Review> reviewList = reviews.findByWorkOrderIdOrderByReviewedAtAsc(wo.getId());
        Set<UUID> userIds = new HashSet<>();
        results.values().forEach(r -> userIds.add(r.getRecordedBy()));
        noteList.forEach(n -> userIds.add(n.getAuthorId()));
        submissionList.forEach(s -> userIds.add(s.getSubmittedBy()));
        reviewList.forEach(r -> userIds.add(r.getReviewerId()));
        Map<UUID, String> names = views.userNames(me.organisationId(), userIds);

        List<WorkOrderDtos.ChecklistItemView> checklist = items.stream().map(i -> {
            InspectionResult r = results.get(i.getId());
            return new WorkOrderDtos.ChecklistItemView(i.getId(), i.getDescription(), i.isRequired(), i.getSortOrder(),
                    r == null ? null : r.getResult(), r == null ? null : r.getNotes(),
                    r == null ? null : r.getRecordedBy(), r == null ? null : names.get(r.getRecordedBy()),
                    r == null ? null : r.getRecordedAt());
        }).toList();
        List<WorkOrderDtos.NoteView> noteViews = noteList.stream().map(n -> new WorkOrderDtos.NoteView(n.getId(),
                n.getAuthorId(), names.get(n.getAuthorId()), n.getNote(), n.getCreatedAt())).toList();
        List<WorkOrderDtos.SubmissionView> submissionViews = submissionList.stream()
                .map(s -> new WorkOrderDtos.SubmissionView(s.getId(), s.getSubmittedBy(), names.get(s.getSubmittedBy()),
                        s.getCompletionNotes(), s.getInspectionOutcome(), s.getSubmittedAt())).toList();
        List<WorkOrderDtos.ReviewView> reviewViews = reviewList.stream()
                .map(r -> new WorkOrderDtos.ReviewView(r.getId(), r.getReviewerId(), names.get(r.getReviewerId()),
                        r.getDecision(), r.getComments(), r.getReviewedAt())).toList();
        List<WorkOrderDtos.WorkOrderResponse> repairs = views.toResponses(me.organisationId(),
                workOrders.findByOriginWorkOrderIdOrderByCreatedAtAsc(wo.getId()), today);
        List<AuditController.AuditViews.AuditEntry> timeline = auditViews.toEntries(
                auditLogs.findByOrganisationIdAndEntityTypeAndEntityIdOrderByCreatedAtAsc(me.organisationId(),
                        "WORK_ORDER", wo.getId()));
        return new WorkOrderDtos.WorkOrderDetail(views.toResponse(me.organisationId(), wo, today), checklist,
                noteViews, submissionViews, reviewViews, repairs, timeline, allowedActions(me, wo, items, results));
    }

    // ---------------------------------------------------------------- updates

    @Transactional
    public WorkOrderDtos.WorkOrderResponse update(AuthenticatedUser me, UUID id, WorkOrderDtos.UpdateRequest req) {
        WorkOrder wo = load(me, id);
        access.requireManagerForLocation(me, wo.getLocationId());
        if (wo.getStatus().isFinal() || wo.getStatus() == WorkOrderStatus.SUBMITTED) {
            throw ApiException.invalidTransition("Completed, cancelled or submitted work cannot be edited");
        }
        if (!req.dueDate().equals(wo.getDueDate())) {
            validateDueDate(me, req.dueDate());
        }
        Map<String, Object> changes = new LinkedHashMap<>();
        change(changes, "title", wo.getTitle(), req.title().trim());
        change(changes, "description", wo.getDescription(), isBlank(req.description()) ? null : req.description().trim());
        change(changes, "priority", wo.getPriority().name(), req.priority().name());
        change(changes, "dueDate", wo.getDueDate().toString(), req.dueDate().toString());
        wo.setTitle(req.title().trim());
        wo.setDescription(isBlank(req.description()) ? null : req.description().trim());
        wo.setPriority(req.priority());
        wo.setDueDate(req.dueDate());
        workOrders.save(wo);
        if (!changes.isEmpty()) {
            audit.record("WORK_ORDER_UPDATED", "WORK_ORDER", wo.getId(), wo.getAssetId(), changes);
        }
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    /** Assigns or reassigns a technician (FR-009). The previous assignee stays in the audit trail. */
    @Transactional
    public WorkOrderDtos.WorkOrderResponse assign(AuthenticatedUser me, UUID id, UUID technicianId) {
        WorkOrder wo = load(me, id);
        access.requireManagerForLocation(me, wo.getLocationId());
        if (!WorkOrderStatus.ACTIVE.contains(wo.getStatus())) {
            throw ApiException.invalidTransition("Work in status " + wo.getStatus() + " cannot be assigned");
        }
        validateTechnician(me, technicianId, wo.getLocationId());
        UUID previous = wo.getAssignedTo();
        if (technicianId.equals(previous)) {
            throw ApiException.validation("The work order is already assigned to this technician");
        }
        WorkOrderStatus from = wo.getStatus();
        wo.setAssignedTo(technicianId);
        if (from == WorkOrderStatus.OPEN) {
            transition(wo, WorkOrderStatus.ASSIGNED);
        }
        workOrders.save(wo);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("from", previous == null ? null : previous.toString());
        summary.put("to", technicianId.toString());
        summary.put("status", wo.getStatus().name());
        audit.record(previous == null ? "WORK_ORDER_ASSIGNED" : "WORK_ORDER_REASSIGNED", "WORK_ORDER", wo.getId(),
                wo.getAssetId(), summary);
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    /** Starts assigned work, or resumes work that was on hold (FR-010). */
    @Transactional
    public WorkOrderDtos.WorkOrderResponse start(AuthenticatedUser me, UUID id) {
        WorkOrder wo = load(me, id);
        requireCanExecute(me, wo);
        if (wo.getAssignedTo() == null) {
            throw ApiException.invalidTransition("Assign a technician before starting work");
        }
        WorkOrderStatus from = wo.getStatus();
        if (from != WorkOrderStatus.ASSIGNED && from != WorkOrderStatus.ON_HOLD) {
            throw ApiException.invalidTransition("Work can only be started from ASSIGNED or ON_HOLD (current: " + from + ")");
        }
        transition(wo, WorkOrderStatus.IN_PROGRESS);
        workOrders.save(wo);
        audit.record(from == WorkOrderStatus.ON_HOLD ? "WORK_ORDER_RESUMED" : "WORK_ORDER_STARTED", "WORK_ORDER",
                wo.getId(), wo.getAssetId(), Map.of("from", from.name(), "to", wo.getStatus().name()));
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    @Transactional
    public WorkOrderDtos.WorkOrderResponse hold(AuthenticatedUser me, UUID id, String reason) {
        WorkOrder wo = load(me, id);
        requireCanExecute(me, wo);
        if (wo.getStatus() != WorkOrderStatus.IN_PROGRESS) {
            throw ApiException.invalidTransition("Only work in progress can be put on hold");
        }
        transition(wo, WorkOrderStatus.ON_HOLD);
        workOrders.save(wo);
        saveNote(me, wo, "On hold: " + reason.trim());
        audit.record("WORK_ORDER_ON_HOLD", "WORK_ORDER", wo.getId(), wo.getAssetId(), Map.of("reason", reason.trim()));
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    @Transactional
    public WorkOrderDtos.NoteView addNote(AuthenticatedUser me, UUID id, String text) {
        WorkOrder wo = load(me, id);
        requireCanExecute(me, wo);
        if (wo.getStatus().isFinal()) {
            throw ApiException.invalidTransition("Notes cannot be added to completed or cancelled work");
        }
        WorkOrderRecords.Note note = saveNote(me, wo, text.trim());
        audit.record("WORK_ORDER_NOTE_ADDED", "WORK_ORDER", wo.getId(), wo.getAssetId(),
                Map.of("note", truncate(text.trim(), 500)));
        return new WorkOrderDtos.NoteView(note.getId(), me.userId(), me.fullName(), note.getNote(), note.getCreatedAt());
    }

    /** Records checklist results while work is in progress (FR-011). */
    @Transactional
    public WorkOrderDtos.WorkOrderDetail recordResults(AuthenticatedUser me, UUID id,
                                                       List<WorkOrderDtos.ResultInput> inputs) {
        WorkOrder wo = load(me, id);
        requireCanExecute(me, wo);
        if (wo.getStatus() != WorkOrderStatus.IN_PROGRESS) {
            throw ApiException.invalidTransition("Start the work before recording checklist results");
        }
        saveResults(me, wo, inputs);
        return detail(me, id);
    }

    private void saveResults(AuthenticatedUser me, WorkOrder wo, List<WorkOrderDtos.ResultInput> inputs) {
        if (inputs == null || inputs.isEmpty()) return;
        Map<UUID, ChecklistItem> items = checklistItems.findByWorkOrderIdOrderBySortOrderAsc(wo.getId()).stream()
                .collect(Collectors.toMap(ChecklistItem::getId, Function.identity()));
        List<Map<String, Object>> recorded = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (WorkOrderDtos.ResultInput input : inputs) {
            ChecklistItem item = items.get(input.checklistItemId());
            if (item == null) {
                throw ApiException.validation("Checklist item " + input.checklistItemId() + " does not belong to this work order");
            }
            if (!seen.add(item.getId())) {
                throw ApiException.validation("Checklist item " + item.getId() + " appears more than once");
            }
            if (input.result() == InspectionResult.Value.FAIL && isBlank(input.notes())) {
                throw ApiException.validation("Add a note describing the failure for: " + item.getDescription());
            }
            InspectionResult r = inspectionResults.findByChecklistItemId(item.getId()).orElseGet(() -> {
                InspectionResult created = new InspectionResult();
                created.setId(UUID.randomUUID());
                created.setOrganisationId(me.organisationId());
                created.setChecklistItemId(item.getId());
                return created;
            });
            InspectionResult.Value previous = r.getResult();
            r.setResult(input.result());
            r.setNotes(isBlank(input.notes()) ? null : input.notes().trim());
            r.setRecordedBy(me.userId());
            r.setRecordedAt(Instant.now());
            inspectionResults.save(r);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("item", item.getDescription());
            entry.put("result", input.result().name());
            if (previous != null && previous != input.result()) entry.put("previous", previous.name());
            if (r.getNotes() != null) entry.put("notes", truncate(r.getNotes(), 500));
            recorded.add(entry);
        }
        audit.record("INSPECTION_RESULTS_RECORDED", "WORK_ORDER", wo.getId(), wo.getAssetId(),
                Map.of("results", recorded));
    }

    /** Technician completion submission (FR-013). The technician can never close work directly. */
    @Transactional
    public WorkOrderDtos.WorkOrderResponse submit(AuthenticatedUser me, UUID id, WorkOrderDtos.SubmitRequest req) {
        WorkOrder wo = load(me, id);
        requireCanExecute(me, wo);
        if (wo.getStatus() != WorkOrderStatus.IN_PROGRESS) {
            throw ApiException.invalidTransition("Only work in progress can be submitted (current: " + wo.getStatus() + ")");
        }
        if (isBlank(req.completionNotes())) {
            throw ApiException.validation("Completion notes are required");
        }
        saveResults(me, wo, req.checklistResults());

        List<ChecklistItem> items = checklistItems.findByWorkOrderIdOrderBySortOrderAsc(wo.getId());
        Map<UUID, InspectionResult> results = items.isEmpty() ? Map.of()
                : inspectionResults.findByChecklistItemIdIn(items.stream().map(ChecklistItem::getId).toList())
                .stream().collect(Collectors.toMap(InspectionResult::getChecklistItemId, Function.identity()));
        List<String> missing = items.stream().filter(i -> i.isRequired() && !results.containsKey(i.getId()))
                .map(ChecklistItem::getDescription).toList();
        if (!missing.isEmpty()) {
            throw ApiException.validation("Record a result for every required checklist item before submitting: "
                    + String.join("; ", missing));
        }
        WorkOrder.InspectionOutcome outcome = null;
        if (!items.isEmpty()) {
            boolean failed = results.values().stream().anyMatch(r -> r.getResult() == InspectionResult.Value.FAIL);
            outcome = failed ? WorkOrder.InspectionOutcome.FAILED : WorkOrder.InspectionOutcome.PASSED;
        }
        Instant now = Instant.now();
        transition(wo, WorkOrderStatus.SUBMITTED);
        wo.setCompletionNotes(req.completionNotes().trim());
        wo.setSubmittedBy(me.userId());
        wo.setSubmittedAt(now);
        wo.setInspectionOutcome(outcome);
        workOrders.save(wo);

        WorkOrderRecords.Submission submission = new WorkOrderRecords.Submission();
        submission.setId(UUID.randomUUID());
        submission.setOrganisationId(me.organisationId());
        submission.setWorkOrderId(wo.getId());
        submission.setSubmittedBy(me.userId());
        submission.setCompletionNotes(wo.getCompletionNotes());
        submission.setInspectionOutcome(outcome);
        submission.setSubmittedAt(now);
        submissions.save(submission);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("completionNotes", truncate(wo.getCompletionNotes(), 1000));
        if (outcome != null) {
            summary.put("inspectionOutcome", outcome.name());
            summary.put("results", items.stream().filter(i -> results.containsKey(i.getId())).map(i -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("item", i.getDescription());
                m.put("result", results.get(i.getId()).getResult().name());
                if (results.get(i.getId()).getNotes() != null) m.put("notes", truncate(results.get(i.getId()).getNotes(), 500));
                return m;
            }).toList());
        }
        audit.record(wo.getWorkType() == WorkType.INSPECTION ? "INSPECTION_SUBMITTED" : "WORK_ORDER_SUBMITTED",
                "WORK_ORDER", wo.getId(), wo.getAssetId(), summary);
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    /** Manager review: approve and close, or return for correction (FR-014). */
    @Transactional
    public WorkOrderDtos.WorkOrderResponse review(AuthenticatedUser me, UUID id, WorkOrderDtos.ReviewRequest req) {
        WorkOrder wo = load(me, id);
        access.requireManagerForLocation(me, wo.getLocationId());
        if (wo.getStatus() != WorkOrderStatus.SUBMITTED) {
            throw ApiException.invalidTransition("Only submitted work can be reviewed (current: " + wo.getStatus() + ")");
        }
        boolean approve = req.decision() == WorkOrderDtos.ReviewAction.APPROVE;
        if (!approve && isBlank(req.comments())) {
            throw ApiException.validation("A reason is required when returning work for correction");
        }
        Instant now = Instant.now();
        if (approve) {
            transition(wo, WorkOrderStatus.COMPLETED);
            wo.setCompletedAt(now);
        } else {
            transition(wo, WorkOrderStatus.IN_PROGRESS);
        }
        workOrders.save(wo);
        WorkOrderRecords.Review review = saveReview(me, wo,
                approve ? WorkOrderRecords.Review.Decision.APPROVED : WorkOrderRecords.Review.Decision.RETURNED,
                req.comments(), now);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("decision", review.getDecision().name());
        if (review.getComments() != null) summary.put("comments", truncate(review.getComments(), 1000));
        summary.put("status", wo.getStatus().name());
        if (wo.getInspectionOutcome() != null) summary.put("inspectionOutcome", wo.getInspectionOutcome().name());
        audit.record(approve ? "WORK_ORDER_APPROVED" : "WORK_ORDER_RETURNED", "WORK_ORDER", wo.getId(),
                wo.getAssetId(), summary);
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    /** Reopens completed work. The original completion and review records are preserved (BR-019). */
    @Transactional
    public WorkOrderDtos.WorkOrderResponse reopen(AuthenticatedUser me, UUID id, String reason) {
        WorkOrder wo = load(me, id);
        access.requireManagerForLocation(me, wo.getLocationId());
        if (wo.getStatus() != WorkOrderStatus.COMPLETED) {
            throw ApiException.invalidTransition("Only completed work can be reopened");
        }
        Instant previousCompletion = wo.getCompletedAt();
        transition(wo, WorkOrderStatus.IN_PROGRESS);
        wo.setCompletedAt(null);
        wo.setReopenCount(wo.getReopenCount() + 1);
        workOrders.save(wo);
        saveReview(me, wo, WorkOrderRecords.Review.Decision.REOPENED, reason, Instant.now());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("reason", truncate(reason.trim(), 1000));
        summary.put("previousCompletedAt", previousCompletion == null ? null : previousCompletion.toString());
        summary.put("reopenCount", wo.getReopenCount());
        audit.record("WORK_ORDER_REOPENED", "WORK_ORDER", wo.getId(), wo.getAssetId(), summary);
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    @Transactional
    public WorkOrderDtos.WorkOrderResponse cancel(AuthenticatedUser me, UUID id, String reason) {
        WorkOrder wo = load(me, id);
        access.requireManagerForLocation(me, wo.getLocationId());
        if (!wo.getStatus().canTransitionTo(WorkOrderStatus.CANCELLED)) {
            throw ApiException.invalidTransition("Work in status " + wo.getStatus() + " cannot be cancelled");
        }
        WorkOrderStatus from = wo.getStatus();
        transition(wo, WorkOrderStatus.CANCELLED);
        wo.setCancelledAt(Instant.now());
        workOrders.save(wo);
        audit.record("WORK_ORDER_CANCELLED", "WORK_ORDER", wo.getId(), wo.getAssetId(),
                Map.of("from", from.name(), "reason", truncate(reason.trim(), 1000)));
        return views.toResponse(me.organisationId(), wo, today(me));
    }

    // ---------------------------------------------------------------- helpers

    public WorkOrder load(AuthenticatedUser me, UUID id) {
        return workOrders.findByIdAndOrganisationId(id, me.organisationId())
                .orElseThrow(() -> ApiException.notFound("Work order"));
    }

    /** Admins and location-scoped Managers/Viewers see location work; Technicians see only their own. */
    public WorkOrder loadForView(AuthenticatedUser me, UUID id) {
        WorkOrder wo = load(me, id);
        if (me.role() == Role.TECHNICIAN) {
            if (!me.userId().equals(wo.getAssignedTo())) {
                throw ApiException.forbidden("This work order is not assigned to you");
            }
        } else {
            access.requireLocation(me, wo.getLocationId());
        }
        return wo;
    }

    private void requireCanExecute(AuthenticatedUser me, WorkOrder wo) {
        switch (me.role()) {
            case TECHNICIAN -> {
                if (!me.userId().equals(wo.getAssignedTo())) {
                    throw ApiException.forbidden("Technicians can only update work assigned to them");
                }
                access.requireLocation(me, wo.getLocationId());
            }
            case ADMIN, MANAGER -> access.requireLocation(me, wo.getLocationId());
            default -> throw ApiException.forbidden("Viewers have read-only access");
        }
    }

    private static void transition(WorkOrder wo, WorkOrderStatus target) {
        if (!wo.getStatus().canTransitionTo(target)) {
            throw ApiException.invalidTransition("Cannot change status from " + wo.getStatus() + " to " + target);
        }
        wo.setStatus(target);
    }

    private void validateTechnician(AuthenticatedUser me, UUID technicianId, UUID locationId) {
        User tech = users.findByIdAndOrganisationId(technicianId, me.organisationId())
                .orElseThrow(() -> ApiException.validation("Technician not found in this organisation"));
        if (tech.getRole() != Role.TECHNICIAN) {
            throw ApiException.validation(tech.getFullName() + " is not a technician");
        }
        if (!tech.isActive()) {
            throw ApiException.validation(tech.getFullName() + " is not an active user");
        }
        if (!userLocations.existsByUserIdAndLocationId(tech.getId(), locationId)) {
            throw ApiException.validation(tech.getFullName() + " is not authorised for this location");
        }
    }

    private void validateDueDate(AuthenticatedUser me, LocalDate dueDate) {
        LocalDate today = today(me);
        if (dueDate.isBefore(today.minusYears(1)) || dueDate.isAfter(today.plusYears(10))) {
            throw ApiException.validation("Due date must be within one year in the past and ten years in the future");
        }
    }

    private WorkOrderRecords.Note saveNote(AuthenticatedUser me, WorkOrder wo, String text) {
        WorkOrderRecords.Note note = new WorkOrderRecords.Note();
        note.setId(UUID.randomUUID());
        note.setOrganisationId(me.organisationId());
        note.setWorkOrderId(wo.getId());
        note.setAuthorId(me.userId());
        note.setNote(text);
        note.setCreatedAt(Instant.now());
        return notes.save(note);
    }

    private WorkOrderRecords.Review saveReview(AuthenticatedUser me, WorkOrder wo,
                                               WorkOrderRecords.Review.Decision decision, String comments,
                                               Instant at) {
        WorkOrderRecords.Review review = new WorkOrderRecords.Review();
        review.setId(UUID.randomUUID());
        review.setOrganisationId(me.organisationId());
        review.setWorkOrderId(wo.getId());
        review.setReviewerId(me.userId());
        review.setDecision(decision);
        review.setComments(isBlank(comments) ? null : comments.trim());
        review.setReviewedAt(at);
        return reviews.save(review);
    }

    private boolean hasFailure(WorkOrder inspection) {
        return inspection.getInspectionOutcome() == WorkOrder.InspectionOutcome.FAILED || !failedItems(inspection).isEmpty();
    }

    private List<ChecklistItem> failedItems(WorkOrder wo) {
        List<ChecklistItem> items = checklistItems.findByWorkOrderIdOrderBySortOrderAsc(wo.getId());
        if (items.isEmpty()) return List.of();
        Set<UUID> failed = inspectionResults.findByChecklistItemIdIn(items.stream().map(ChecklistItem::getId).toList())
                .stream().filter(r -> r.getResult() == InspectionResult.Value.FAIL)
                .map(InspectionResult::getChecklistItemId).collect(Collectors.toSet());
        return items.stream().filter(i -> failed.contains(i.getId())).toList();
    }

    /** The actions the caller can take now; the UI uses this to show only valid buttons. */
    private List<String> allowedActions(AuthenticatedUser me, WorkOrder wo, List<ChecklistItem> items,
                                        Map<UUID, InspectionResult> results) {
        List<String> actions = new ArrayList<>();
        boolean manager = me.canManage() && access.scopeOf(me).allows(wo.getLocationId());
        boolean executor = manager || (me.role() == Role.TECHNICIAN && me.userId().equals(wo.getAssignedTo()));
        WorkOrderStatus s = wo.getStatus();
        if (manager && WorkOrderStatus.ACTIVE.contains(s)) {
            actions.add(ACTION_EDIT);
            actions.add(ACTION_ASSIGN);
        }
        if (executor && wo.getAssignedTo() != null && (s == WorkOrderStatus.ASSIGNED || s == WorkOrderStatus.ON_HOLD)) {
            actions.add(ACTION_START);
        }
        if (executor && s == WorkOrderStatus.IN_PROGRESS) {
            actions.add(ACTION_HOLD);
            if (!items.isEmpty()) actions.add(ACTION_RECORD_RESULTS);
            actions.add(ACTION_SUBMIT);
        }
        if (executor && !s.isFinal()) actions.add(ACTION_ADD_NOTE);
        if (manager && s == WorkOrderStatus.SUBMITTED) actions.add(ACTION_REVIEW);
        if (manager && s == WorkOrderStatus.COMPLETED) actions.add(ACTION_REOPEN);
        if (manager && s.canTransitionTo(WorkOrderStatus.CANCELLED)) actions.add(ACTION_CANCEL);
        boolean failed = wo.getInspectionOutcome() == WorkOrder.InspectionOutcome.FAILED
                || results.values().stream().anyMatch(r -> r.getResult() == InspectionResult.Value.FAIL);
        if (manager && wo.getWorkType() == WorkType.INSPECTION && failed) actions.add(ACTION_CREATE_REPAIR);
        return actions;
    }

    private LocalDate today(AuthenticatedUser me) {
        return clock.today(me.organisationId());
    }

    private static void change(Map<String, Object> changes, String field, Object from, Object to) {
        if (!Objects.equals(from, to)) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("from", from);
            c.put("to", to);
            changes.put(field, c);
        }
    }

    private static Long parseNumber(String search) {
        if (isBlank(search)) return null;
        String digits = search.trim().toUpperCase().replace("WO-", "").replace("#", "");
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
