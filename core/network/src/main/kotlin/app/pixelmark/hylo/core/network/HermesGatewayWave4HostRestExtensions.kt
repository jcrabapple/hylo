package app.pixelmark.hylo.core.network

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AnalyticsUsageResponse
import app.pixelmark.hylo.core.protocol.BackgroundActionStartResponse
import app.pixelmark.hylo.core.protocol.BrowserRecordingSynthesizeRequest
import app.pixelmark.hylo.core.protocol.BrowserRecordingSynthesizeResponse
import app.pixelmark.hylo.core.protocol.BrowserSessionCreateRequest
import app.pixelmark.hylo.core.protocol.BrowserSessionDescriptor
import app.pixelmark.hylo.core.protocol.BrowserSessionsResponse
import app.pixelmark.hylo.core.protocol.ConfigIssuesResponse
import app.pixelmark.hylo.core.protocol.ConfigSchemaResponse
import app.pixelmark.hylo.core.protocol.CuratorPauseRequest
import app.pixelmark.hylo.core.protocol.CuratorPauseResponse
import app.pixelmark.hylo.core.protocol.CuratorStatusResponse
import app.pixelmark.hylo.core.protocol.EnvVarDeleteRequest
import app.pixelmark.hylo.core.protocol.EnvVarDeleteResponse
import app.pixelmark.hylo.core.protocol.EnvVarEntry
import app.pixelmark.hylo.core.protocol.EnvVarRevealRequest
import app.pixelmark.hylo.core.protocol.EnvVarRevealResponse
import app.pixelmark.hylo.core.protocol.EnvVarUpdateRequest
import app.pixelmark.hylo.core.protocol.EnvVarUpdateResponse
import app.pixelmark.hylo.core.protocol.FsDefaultCwdResponse
import app.pixelmark.hylo.core.protocol.FsGitRootResponse
import app.pixelmark.hylo.core.protocol.FsListResponse
import app.pixelmark.hylo.core.protocol.FsReadTextResponse
import app.pixelmark.hylo.core.protocol.FsRenameRequest
import app.pixelmark.hylo.core.protocol.FsRenameResponse
import app.pixelmark.hylo.core.protocol.FsWriteTextRequest
import app.pixelmark.hylo.core.protocol.FsWriteTextResponse
import app.pixelmark.hylo.core.protocol.GatewayOkResponse
import app.pixelmark.hylo.core.protocol.GitBranchSwitchBody
import app.pixelmark.hylo.core.protocol.GitBranchSwitchResponse
import app.pixelmark.hylo.core.protocol.GitBranchesResponse
import app.pixelmark.hylo.core.protocol.GitCommitBody
import app.pixelmark.hylo.core.protocol.GitCreatePrResponse
import app.pixelmark.hylo.core.protocol.GitDiffResponse
import app.pixelmark.hylo.core.protocol.GitFileBody
import app.pixelmark.hylo.core.protocol.GitPathBody
import app.pixelmark.hylo.core.protocol.GitPrListBody
import app.pixelmark.hylo.core.protocol.GitPrListResponse
import app.pixelmark.hylo.core.protocol.GitReviewListResponse
import app.pixelmark.hylo.core.protocol.GitShipInfoResponse
import app.pixelmark.hylo.core.protocol.GitStatusResponse
import app.pixelmark.hylo.core.protocol.GitWorktreeAddBody
import app.pixelmark.hylo.core.protocol.GitWorktreeAddResponse
import app.pixelmark.hylo.core.protocol.GitWorktreeRemoveBody
import app.pixelmark.hylo.core.protocol.GitWorktreeRemoveResponse
import app.pixelmark.hylo.core.protocol.GitWorktreesResponse
import app.pixelmark.hylo.core.protocol.HermesUpdateCancelResponse
import app.pixelmark.hylo.core.protocol.HermesUpdateChannelRequest
import app.pixelmark.hylo.core.protocol.HermesUpdateCheckResponse
import app.pixelmark.hylo.core.protocol.HermesUpdateStartRequest
import app.pixelmark.hylo.core.protocol.HermesUpdateStartResponse
import app.pixelmark.hylo.core.protocol.HostLogsResponse
import app.pixelmark.hylo.core.protocol.LearningGraphResponse
import app.pixelmark.hylo.core.protocol.LearningNodeDeleteRequest
import app.pixelmark.hylo.core.protocol.LearningNodeEditRequest
import app.pixelmark.hylo.core.protocol.LearningNodeReadResponse
import app.pixelmark.hylo.core.protocol.ManagedFileDeleteRequest
import app.pixelmark.hylo.core.protocol.ManagedFileMutationResponse
import app.pixelmark.hylo.core.protocol.ManagedFilesListResponse
import app.pixelmark.hylo.core.protocol.ManagedMkdirRequest
import app.pixelmark.hylo.core.protocol.MemoryProviderSelectRequest
import app.pixelmark.hylo.core.protocol.MemoryProviderSelectResponse
import app.pixelmark.hylo.core.protocol.MemoryResetRequest
import app.pixelmark.hylo.core.protocol.MemoryResetResponse
import app.pixelmark.hylo.core.protocol.MemoryStatusResponse
import app.pixelmark.hylo.core.protocol.RawConfigResponse
import app.pixelmark.hylo.core.protocol.RawConfigUpdateRequest
import java.io.InputStream

// ── Pillar 3A: Host Workspace Files (`/api/fs/*`, `/api/files/*`) ────────────────────────────────

suspend fun HermesGatewayRestClient.getFsDefaultCwd(
    machine: MachineEntity,
    profile: String?,
): FsDefaultCwdResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "fs", "default-cwd"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = FsDefaultCwdResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getFsGitRoot(
    machine: MachineEntity,
    path: String,
    profile: String?,
): FsGitRootResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "fs", "git-root"), listOf("path" to path, "profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = FsGitRootResponse.serializer(),
)

suspend fun HermesGatewayRestClient.listFsDirectory(
    machine: MachineEntity,
    path: String,
    profile: String?,
): FsListResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "fs", "list"), listOf("path" to path, "profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = FsListResponse.serializer(),
)

suspend fun HermesGatewayRestClient.readFsTextFile(
    machine: MachineEntity,
    path: String,
    profile: String?,
): FsReadTextResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "fs", "read-text"), listOf("path" to path, "profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = FsReadTextResponse.serializer(),
)

suspend fun HermesGatewayRestClient.writeFsTextFile(
    machine: MachineEntity,
    path: String,
    content: String,
    profile: String?,
): FsWriteTextResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "fs", "write-text"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            FsWriteTextRequest.serializer(),
            FsWriteTextRequest(path = path, content = content),
        )
    },
    serializer = FsWriteTextResponse.serializer(),
)

suspend fun HermesGatewayRestClient.renameFsPath(
    machine: MachineEntity,
    path: String,
    newName: String,
    profile: String?,
): FsRenameResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "fs", "rename"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(FsRenameRequest.serializer(), FsRenameRequest(path = path, name = newName))
    },
    serializer = FsRenameResponse.serializer(),
)

suspend fun HermesGatewayRestClient.listManagedFiles(
    machine: MachineEntity,
    path: String?,
): ManagedFilesListResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "files"), listOf("path" to path)),
    method = "GET",
    bodyFactory = { null },
    serializer = ManagedFilesListResponse.serializer(),
)

suspend fun HermesGatewayRestClient.uploadManagedFileStream(
    machine: MachineEntity,
    remotePath: String,
    fileName: String,
    bytes: ByteArray,
    mimeType: String = "application/octet-stream",
    overwrite: Boolean = true,
): ManagedFileMutationResponse {
    if (bytes.size.toLong() > HermesGatewayRestClient.MAX_MANAGED_FILE_UPLOAD_BYTES) {
        val capMib = HermesGatewayRestClient.MAX_MANAGED_FILE_UPLOAD_BYTES / (1024L * 1024L)
        throw GatewayNetworkException(
            GatewayNetworkError.HttpStatus(
                statusCode = 413,
                detail = "File is too large; cap is $capMib MiB",
            ),
        )
    }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "files", "upload-stream")),
        method = "POST",
        bodyFactory = {
            buildMultipartFileUploadBody(
                remotePath = remotePath,
                fileName = fileName,
                bytes = bytes,
                mimeType = mimeType,
                overwrite = overwrite,
            )
        },
        serializer = ManagedFileMutationResponse.serializer(),
        writeTimeoutSeconds = 120L,
    )
}

suspend fun HermesGatewayRestClient.uploadManagedFileStream(
    machine: MachineEntity,
    remotePath: String,
    fileName: String,
    contentLengthBytes: Long = -1L,
    mimeType: String = "application/octet-stream",
    overwrite: Boolean = true,
    maxBytes: Long = HermesGatewayRestClient.MAX_MANAGED_FILE_UPLOAD_BYTES,
    streamProvider: () -> InputStream,
): ManagedFileMutationResponse {
    if (contentLengthBytes > maxBytes) {
        val capMib = maxBytes / (1024L * 1024L)
        throw GatewayNetworkException(
            GatewayNetworkError.HttpStatus(
                statusCode = 413,
                detail = "File is too large; cap is $capMib MiB",
            ),
        )
    }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "files", "upload-stream")),
        method = "POST",
        bodyFactory = {
            buildStreamingMultipartFileUploadBody(
                remotePath = remotePath,
                fileName = fileName,
                mimeType = mimeType,
                overwrite = overwrite,
                contentLengthBytes = contentLengthBytes,
                maxBytes = maxBytes,
                streamProvider = streamProvider,
            )
        },
        serializer = ManagedFileMutationResponse.serializer(),
        writeTimeoutSeconds = 120L,
    )
}

suspend fun HermesGatewayRestClient.createManagedDirectory(
    machine: MachineEntity,
    path: String,
): ManagedFileMutationResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "files", "mkdir")),
    method = "POST",
    bodyFactory = { encodeJsonBody(ManagedMkdirRequest.serializer(), ManagedMkdirRequest(path)) },
    serializer = ManagedFileMutationResponse.serializer(),
)

suspend fun HermesGatewayRestClient.deleteManagedPath(
    machine: MachineEntity,
    path: String,
    recursive: Boolean = false,
): ManagedFileMutationResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "files")),
    method = "DELETE",
    bodyFactory = {
        encodeJsonBody(
            ManagedFileDeleteRequest.serializer(),
            ManagedFileDeleteRequest(path = path, recursive = recursive),
        )
    },
    serializer = ManagedFileMutationResponse.serializer(),
)

// ── Pillar 3B: Git Review, Diff, Commit, Push, PR & Worktrees (`/api/git/*`) ─────────────────────

suspend fun HermesGatewayRestClient.getGitStatus(
    machine: MachineEntity,
    path: String,
): GitStatusResponse? = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "status"), listOf("path" to path)),
    method = "GET",
    bodyFactory = { null },
    serializer = GitStatusResponse.serializer().nullable,
)

suspend fun HermesGatewayRestClient.getGitBranches(
    machine: MachineEntity,
    path: String,
): GitBranchesResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "branches"), listOf("path" to path)),
    method = "GET",
    bodyFactory = { null },
    serializer = GitBranchesResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getGitWorktrees(
    machine: MachineEntity,
    path: String,
): GitWorktreesResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "worktrees"), listOf("path" to path)),
    method = "GET",
    bodyFactory = { null },
    serializer = GitWorktreesResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getGitReviewList(
    machine: MachineEntity,
    path: String,
    scope: String = "uncommitted",
    base: String? = null,
): GitReviewListResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "git", "review", "list"),
        listOf("path" to path, "scope" to scope, "base" to base),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = GitReviewListResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getGitReviewDiff(
    machine: MachineEntity,
    path: String,
    file: String,
    scope: String = "uncommitted",
    staged: Boolean = false,
): GitDiffResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "git", "review", "diff"),
        listOf(
            "path" to path,
            "file" to file,
            "scope" to scope,
            "staged" to if (staged) "true" else "false",
        ),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = GitDiffResponse.serializer(),
)

suspend fun HermesGatewayRestClient.stageGitFile(
    machine: MachineEntity,
    path: String,
    file: String? = null,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "review", "stage")),
    method = "POST",
    bodyFactory = { encodeJsonBody(GitFileBody.serializer(), GitFileBody(path = path, file = file)) },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.unstageGitFile(
    machine: MachineEntity,
    path: String,
    file: String? = null,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "review", "unstage")),
    method = "POST",
    bodyFactory = { encodeJsonBody(GitFileBody.serializer(), GitFileBody(path = path, file = file)) },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.revertGitFile(
    machine: MachineEntity,
    path: String,
    file: String? = null,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "review", "revert")),
    method = "POST",
    bodyFactory = { encodeJsonBody(GitFileBody.serializer(), GitFileBody(path = path, file = file)) },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.commitGitChanges(
    machine: MachineEntity,
    path: String,
    message: String,
    push: Boolean = false,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "review", "commit")),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            GitCommitBody.serializer(),
            GitCommitBody(path = path, message = message, push = push),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.pushGitBranch(
    machine: MachineEntity,
    path: String,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "review", "push")),
    method = "POST",
    bodyFactory = { encodeJsonBody(GitPathBody.serializer(), GitPathBody(path = path)) },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getGitShipInfo(
    machine: MachineEntity,
    path: String,
): GitShipInfoResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "review", "ship-info"), listOf("path" to path)),
    method = "GET",
    bodyFactory = { null },
    serializer = GitShipInfoResponse.serializer(),
)

suspend fun HermesGatewayRestClient.listGitPrs(
    machine: MachineEntity,
    path: String,
): GitPrListResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "review", "pr-list")),
    method = "POST",
    bodyFactory = { encodeJsonBody(GitPrListBody.serializer(), GitPrListBody(path = path)) },
    serializer = GitPrListResponse.serializer(),
)

suspend fun HermesGatewayRestClient.createGitPr(
    machine: MachineEntity,
    path: String,
): GitCreatePrResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "review", "create-pr")),
    method = "POST",
    bodyFactory = { encodeJsonBody(GitPathBody.serializer(), GitPathBody(path = path)) },
    serializer = GitCreatePrResponse.serializer(),
)

suspend fun HermesGatewayRestClient.addGitWorktree(
    machine: MachineEntity,
    request: GitWorktreeAddBody,
): GitWorktreeAddResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "worktree", "add")),
    method = "POST",
    bodyFactory = { encodeJsonBody(GitWorktreeAddBody.serializer(), request) },
    serializer = GitWorktreeAddResponse.serializer(),
)

suspend fun HermesGatewayRestClient.removeGitWorktree(
    machine: MachineEntity,
    path: String,
    worktreePath: String,
    force: Boolean = false,
): GitWorktreeRemoveResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "worktree", "remove")),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            GitWorktreeRemoveBody.serializer(),
            GitWorktreeRemoveBody(path = path, worktreePath = worktreePath, force = force),
        )
    },
    serializer = GitWorktreeRemoveResponse.serializer(),
)

suspend fun HermesGatewayRestClient.switchGitBranch(
    machine: MachineEntity,
    path: String,
    branch: String,
): GitBranchSwitchResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "git", "branch", "switch")),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(GitBranchSwitchBody.serializer(), GitBranchSwitchBody(path = path, branch = branch))
    },
    serializer = GitBranchSwitchResponse.serializer(),
)

// ── Pillar 4B: Memory, Learning Graph & Curator ──────────────────────────────────────────────────

suspend fun HermesGatewayRestClient.getMemoryStatus(
    machine: MachineEntity,
    profile: String?,
): MemoryStatusResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "memory"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = MemoryStatusResponse.serializer(),
)

suspend fun HermesGatewayRestClient.selectMemoryProvider(
    machine: MachineEntity,
    profile: String?,
    provider: String,
): MemoryProviderSelectResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "memory", "provider"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(MemoryProviderSelectRequest.serializer(), MemoryProviderSelectRequest(provider))
    },
    serializer = MemoryProviderSelectResponse.serializer(),
)

suspend fun HermesGatewayRestClient.resetMemoryStore(
    machine: MachineEntity,
    profile: String?,
    target: String = "all",
): MemoryResetResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "memory", "reset"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { encodeJsonBody(MemoryResetRequest.serializer(), MemoryResetRequest(target)) },
    serializer = MemoryResetResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getLearningGraph(
    machine: MachineEntity,
    profile: String?,
): LearningGraphResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "learning", "graph"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = LearningGraphResponse.serializer(),
)

suspend fun HermesGatewayRestClient.readLearningNode(
    machine: MachineEntity,
    nodeId: String,
    profile: String?,
): LearningNodeReadResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "learning", "node"), listOf("id" to nodeId, "profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = LearningNodeReadResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateLearningNode(
    machine: MachineEntity,
    nodeId: String,
    content: String,
    profile: String?,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "learning", "node"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            LearningNodeEditRequest.serializer(),
            LearningNodeEditRequest(id = nodeId, content = content, profile = profile),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.deleteLearningNode(
    machine: MachineEntity,
    nodeId: String,
    profile: String?,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "learning", "node"), listOf("profile" to profile)),
    method = "DELETE",
    bodyFactory = {
        encodeJsonBody(
            LearningNodeDeleteRequest.serializer(),
            LearningNodeDeleteRequest(id = nodeId, profile = profile),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getCuratorStatus(
    machine: MachineEntity,
    profile: String?,
): CuratorStatusResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "curator"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = CuratorStatusResponse.serializer(),
)

suspend fun HermesGatewayRestClient.setCuratorPaused(
    machine: MachineEntity,
    profile: String?,
    paused: Boolean,
): CuratorPauseResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "curator", "paused"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = { encodeJsonBody(CuratorPauseRequest.serializer(), CuratorPauseRequest(paused)) },
    serializer = CuratorPauseResponse.serializer(),
)

suspend fun HermesGatewayRestClient.runCuratorNow(
    machine: MachineEntity,
    profile: String?,
): BackgroundActionStartResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "curator", "run"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = BackgroundActionStartResponse.serializer(),
)

// ── Pillar 4C: Schema-Driven Config, Raw YAML & `.env` Secrets ───────────────────────────────────

suspend fun HermesGatewayRestClient.getConfigSchema(
    machine: MachineEntity,
    profile: String?,
): ConfigSchemaResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "config", "schema"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = ConfigSchemaResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getConfigIssues(
    machine: MachineEntity,
    profile: String?,
): ConfigIssuesResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "config", "issues"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = ConfigIssuesResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getRawConfigYaml(
    machine: MachineEntity,
    profile: String?,
): RawConfigResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "config", "raw"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = RawConfigResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateRawConfigYaml(
    machine: MachineEntity,
    profile: String?,
    yamlText: String,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "config", "raw"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            RawConfigUpdateRequest.serializer(),
            RawConfigUpdateRequest(yamlText = yamlText, profile = profile),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.listEnvVars(
    machine: MachineEntity,
    profile: String?,
): Map<String, EnvVarEntry> = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "env"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = MapSerializer(String.serializer(), EnvVarEntry.serializer()),
)

suspend fun HermesGatewayRestClient.setEnvVar(
    machine: MachineEntity,
    profile: String?,
    key: String,
    value: String,
): EnvVarUpdateResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "env"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            EnvVarUpdateRequest.serializer(),
            EnvVarUpdateRequest(key = key, value = value, profile = profile),
        )
    },
    serializer = EnvVarUpdateResponse.serializer(),
)

suspend fun HermesGatewayRestClient.deleteEnvVar(
    machine: MachineEntity,
    profile: String?,
    key: String,
): EnvVarDeleteResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "env"), listOf("profile" to profile)),
    method = "DELETE",
    bodyFactory = {
        encodeJsonBody(EnvVarDeleteRequest.serializer(), EnvVarDeleteRequest(key = key, profile = profile))
    },
    serializer = EnvVarDeleteResponse.serializer(),
)

suspend fun HermesGatewayRestClient.revealEnvVar(
    machine: MachineEntity,
    profile: String?,
    key: String,
): EnvVarRevealResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "env", "reveal"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(EnvVarRevealRequest.serializer(), EnvVarRevealRequest(key = key, profile = profile))
    },
    serializer = EnvVarRevealResponse.serializer(),
)

// ── Pillar 4D: Usage Analytics, Live Logs, Doctor, Security Audit & Update ───────────────────────

suspend fun HermesGatewayRestClient.getUsageAnalytics(
    machine: MachineEntity,
    profile: String?,
    days: Int = 30,
): AnalyticsUsageResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "analytics", "usage"),
        listOf("days" to days.coerceIn(1, 365).toString(), "profile" to profile),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = AnalyticsUsageResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getHostLogs(
    machine: MachineEntity,
    profile: String?,
    file: String = "agent",
    lines: Int = 150,
    level: String? = null,
    search: String? = null,
): HostLogsResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "logs"),
        listOf(
            "file" to file,
            "lines" to lines.coerceIn(10, 500).toString(),
            "level" to level?.takeIf { it.isNotBlank() && it != "ALL" },
            "search" to search?.takeIf { it.isNotBlank() },
            "profile" to profile,
        ),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = HostLogsResponse.serializer(),
)

suspend fun HermesGatewayRestClient.runHostDoctor(
    machine: MachineEntity,
    profile: String?,
): BackgroundActionStartResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "ops", "doctor"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = BackgroundActionStartResponse.serializer(),
)

suspend fun HermesGatewayRestClient.runHostSecurityAudit(
    machine: MachineEntity,
    profile: String?,
): BackgroundActionStartResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "ops", "security-audit"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = BackgroundActionStartResponse.serializer(),
)

suspend fun HermesGatewayRestClient.checkHermesUpdate(
    machine: MachineEntity,
    profile: String?,
    force: Boolean = false,
): HermesUpdateCheckResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "hermes", "update", "check"),
        listOf("force" to if (force) "true" else "false", "profile" to profile),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = HermesUpdateCheckResponse.serializer(),
)

suspend fun HermesGatewayRestClient.startHermesUpdate(
    machine: MachineEntity,
    force: Boolean = false,
): HermesUpdateStartResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "hermes", "update")),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            HermesUpdateStartRequest.serializer(),
            HermesUpdateStartRequest(force = force),
        )
    },
    serializer = HermesUpdateStartResponse.serializer(),
)

suspend fun HermesGatewayRestClient.cancelHermesUpdate(
    machine: MachineEntity,
): HermesUpdateCancelResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "hermes", "update", "cancel")),
    method = "POST",
    bodyFactory = { encodeJsonBody(JsonObject.serializer(), JsonObject(emptyMap())) },
    serializer = HermesUpdateCancelResponse.serializer(),
)

suspend fun HermesGatewayRestClient.selectHermesUpdateChannel(
    machine: MachineEntity,
    profile: String?,
    channel: String,
): HermesUpdateCheckResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "hermes", "update", "channel"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            HermesUpdateChannelRequest.serializer(),
            HermesUpdateChannelRequest(channel = channel),
        )
    },
    serializer = HermesUpdateCheckResponse.serializer(),
)

// ── Teammate Mode Phase 2: Browser Sessions (`/api/browser/sessions/*`, plugin fallback) ──────────

internal const val HYLO_BROWSER_PLUGIN_NAME = "hylo-browser"
private val BROWSER_PLUGIN_FALLBACK_STATUS_CODES = setOf(404, 405, 501)

private suspend fun <T> executeBrowserRouteWithPluginFallback(
    primary: suspend () -> T,
    fallback: suspend () -> T,
): T = try {
    primary()
} catch (netEx: GatewayNetworkException) {
    val httpErr = netEx.error as? GatewayNetworkError.HttpStatus
    if (httpErr != null && httpErr.statusCode in BROWSER_PLUGIN_FALLBACK_STATUS_CODES) {
        fallback()
    } else {
        throw netEx
    }
}

suspend fun HermesGatewayRestClient.listBrowserSessions(
    machine: MachineEntity,
    profile: String = "all",
): BrowserSessionsResponse {
    val cleanProfile = profile.trim().takeIf { it.isNotEmpty() }
    return executeBrowserRouteWithPluginFallback(
        primary = {
            executeAuthenticatedJson(
                machineId = machine.machineId,
                baseUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                path = buildApiPath(listOf("api", "browser", "sessions"), listOf("profile" to profile)),
                method = "GET",
                bodyFactory = { null },
                serializer = BrowserSessionsResponse.serializer(),
            )
        },
        fallback = {
            executeAuthenticatedJson(
                machineId = machine.machineId,
                baseUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                path = buildApiPath(
                    listOf("api", "plugins", HYLO_BROWSER_PLUGIN_NAME, "sessions"),
                    listOf("target_profile" to cleanProfile),
                ),
                method = "GET",
                bodyFactory = { null },
                serializer = BrowserSessionsResponse.serializer(),
            )
        },
    )
}

suspend fun HermesGatewayRestClient.closeBrowserSession(
    machine: MachineEntity,
    sessionId: String,
    profile: String? = null,
): GatewayOkResponse {
    val cleanProfile = profile?.trim()?.takeIf { it.isNotEmpty() }
    return executeBrowserRouteWithPluginFallback(
        primary = {
            executeAuthenticatedJson(
                machineId = machine.machineId,
                baseUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                path = buildApiPath(
                    listOf("api", "browser", "sessions", sessionId, "close"),
                    listOf("profile" to profile),
                ),
                method = "POST",
                bodyFactory = { emptyRequestBody() },
                serializer = GatewayOkResponse.serializer(),
            )
        },
        fallback = {
            executeAuthenticatedJson(
                machineId = machine.machineId,
                baseUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                path = buildApiPath(
                    listOf("api", "plugins", HYLO_BROWSER_PLUGIN_NAME, "sessions", sessionId, "close"),
                    listOf("target_profile" to cleanProfile),
                ),
                method = "POST",
                bodyFactory = { emptyRequestBody() },
                serializer = GatewayOkResponse.serializer(),
            )
        },
    )
}

// ── Phase 3B: Show-Once Browser Recording & Workflow Synthesis (`browser_record_v1`) ────────────

private val SAFE_BROWSER_RECORD_ID_REGEX = Regex("^[A-Za-z0-9._-]{1,128}$")

suspend fun HermesGatewayRestClient.createBrowserSession(
    machine: MachineEntity,
    profile: String? = null,
    url: String? = null,
    goal: String? = null,
): BrowserSessionDescriptor {
    val cleanProfile = profile?.trim()?.takeIf { it.isNotEmpty() }
    val requestBody = BrowserSessionCreateRequest(
        profile = cleanProfile,
        url = url?.trim()?.takeIf { it.isNotEmpty() },
        goal = goal?.trim()?.takeIf { it.isNotEmpty() },
    )
    return executeBrowserRouteWithPluginFallback(
        primary = {
            executeAuthenticatedJson(
                machineId = machine.machineId,
                baseUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                path = buildApiPath(listOf("api", "browser", "sessions"), listOf("profile" to profile)),
                method = "POST",
                bodyFactory = { encodeJsonBody(BrowserSessionCreateRequest.serializer(), requestBody) },
                serializer = BrowserSessionDescriptor.serializer(),
            )
        },
        fallback = {
            executeAuthenticatedJson(
                machineId = machine.machineId,
                baseUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                path = buildApiPath(listOf("api", "plugins", HYLO_BROWSER_PLUGIN_NAME, "sessions")),
                method = "POST",
                bodyFactory = { encodeJsonBody(BrowserSessionCreateRequest.serializer(), requestBody) },
                serializer = BrowserSessionDescriptor.serializer(),
            )
        },
    )
}

suspend fun HermesGatewayRestClient.synthesizeBrowserRecording(
    machine: MachineEntity,
    recordingId: String,
    request: BrowserRecordingSynthesizeRequest,
    profile: String? = null,
): BrowserRecordingSynthesizeResponse {
    val cleanId = recordingId.trim()
    if (!SAFE_BROWSER_RECORD_ID_REGEX.matches(cleanId) || cleanId == "." || cleanId == "..") {
        throw GatewayNetworkException(
            GatewayNetworkError.HttpStatus(400, "Invalid browser recording id."),
        )
    }
    val cleanProfile = profile?.trim()?.takeIf { it.isNotEmpty() }
    val effectiveRequest = if (request.profile.isNullOrBlank() && cleanProfile != null) {
        request.copy(profile = cleanProfile)
    } else {
        request
    }
    return executeBrowserRouteWithPluginFallback(
        primary = {
            executeAuthenticatedJson(
                machineId = machine.machineId,
                baseUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                path = buildApiPath(
                    listOf("api", "browser", "recordings", cleanId, "synthesize"),
                    listOf("profile" to profile),
                ),
                method = "POST",
                bodyFactory = { encodeJsonBody(BrowserRecordingSynthesizeRequest.serializer(), effectiveRequest) },
                serializer = BrowserRecordingSynthesizeResponse.serializer(),
            )
        },
        fallback = {
            executeAuthenticatedJson(
                machineId = machine.machineId,
                baseUrl = machine.baseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
                path = buildApiPath(
                    listOf("api", "plugins", HYLO_BROWSER_PLUGIN_NAME, "recordings", cleanId, "synthesize"),
                ),
                method = "POST",
                bodyFactory = { encodeJsonBody(BrowserRecordingSynthesizeRequest.serializer(), effectiveRequest) },
                serializer = BrowserRecordingSynthesizeResponse.serializer(),
            )
        },
    )
}
