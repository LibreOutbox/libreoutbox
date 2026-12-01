// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.engine.ActivityId.Part;
import com.libreoutbox.sequences.model.SequenceDefinition;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.runtime.ProcessInstanceBuilder;
import org.springframework.stereotype.Component;

/**
 * LibreOutbox's only entry into the Flowable process engine outside of delegates. The tenant id of
 * every deployment and process instance is the workspace id, and every query here filters by it, so
 * one workspace can never address another's definitions or instances. The process instance id of a
 * run is the run id. Methods join the caller's transaction.
 */
@Component
@RequiredArgsConstructor
public class SequenceEngine {
    private final RepositoryService repository;
    private final RuntimeService runtime;

    /**
     * Compiles and deploys a published version.
     *
     * @return the id of the deployed process definition
     */
    public String deploy(
            UUID workspaceId,
            UUID sequenceId,
            String sequenceKey,
            int versionNumber,
            SequenceDefinition definition) {
        String tenant = workspaceId.toString();
        Deployment deployment =
                repository
                        .createDeployment()
                        .tenantId(tenant)
                        .name(sequenceKey + " v" + versionNumber)
                        .addBpmnModel(
                                SequenceCompiler.processKey(sequenceId) + ".bpmn20.xml",
                                SequenceCompiler.compile(sequenceId, sequenceKey, definition))
                        .deploy();
        ProcessDefinition deployed =
                repository
                        .createProcessDefinitionQuery()
                        .deploymentId(deployment.getId())
                        .processDefinitionTenantId(tenant)
                        .singleResult();

        return deployed.getId();
    }

    /**
     * Starts the process instance of a run on the version's process definition (whose tenant the
     * instance inherits). Only the instance and the job of its asynchronous journey are written;
     * the first step runs on a worker.
     */
    public void start(UUID runId, String processDefinitionId, Instant expiresAt) {
        ProcessInstanceBuilder builder =
                runtime.createProcessInstanceBuilder()
                        .processDefinitionId(processDefinitionId)
                        .predefineProcessInstanceId(runId.toString());

        if (expiresAt != null) {
            builder.variable(ProcessVariables.EXPIRES_AT, Date.from(expiresAt));
        }

        builder.start();
    }

    /**
     * Signals the run's receive task of a {@code WAIT_FOR_EVENT} step.
     *
     * @return whether the run was waiting there
     */
    public boolean receive(UUID workspaceId, UUID runId, String stepKey) {
        Execution waiting =
                runtime.createExecutionQuery()
                        .executionTenantId(workspaceId.toString())
                        .processInstanceId(runId.toString())
                        .activityId(ActivityId.of(stepKey, Part.WAIT))
                        .singleResult();

        if (waiting == null) {
            return false;
        }

        runtime.trigger(waiting.getId());

        return true;
    }

    /** Deletes the process instance of a run, if it still exists. */
    public void delete(UUID workspaceId, UUID runId, String reason) {
        ProcessInstance instance =
                runtime.createProcessInstanceQuery()
                        .processInstanceTenantId(workspaceId.toString())
                        .processInstanceId(runId.toString())
                        .singleResult();

        if (instance != null) {
            runtime.deleteProcessInstance(instance.getId(), reason);
        }
    }

    /**
     * Deletes up to {@code limit} process instances of a sequence.
     *
     * @return the number deleted (0 when none are left)
     */
    public int deleteInstancesOfSequence(
            UUID workspaceId, UUID sequenceId, String reason, int limit) {
        return deleteAll(
                runtime.createProcessInstanceQuery()
                        .processInstanceTenantId(workspaceId.toString())
                        .processDefinitionKey(SequenceCompiler.processKey(sequenceId))
                        .listPage(0, limit),
                reason);
    }

    /**
     * Deletes up to {@code limit} process instances of a workspace.
     *
     * @return the number deleted (0 when none are left)
     */
    public int deleteInstancesOfWorkspace(UUID workspaceId, String reason, int limit) {
        return deleteAll(
                runtime.createProcessInstanceQuery()
                        .processInstanceTenantId(workspaceId.toString())
                        .listPage(0, limit),
                reason);
    }

    /**
     * Deletes up to {@code limit} deployments of a workspace (with anything left of them).
     *
     * @return the number deleted (0 when none are left)
     */
    public int deleteDeploymentsOfWorkspace(UUID workspaceId, int limit) {
        List<Deployment> deployments =
                repository
                        .createDeploymentQuery()
                        .deploymentTenantId(workspaceId.toString())
                        .listPage(0, limit);
        deployments.forEach(deployment -> repository.deleteDeployment(deployment.getId(), true));

        return deployments.size();
    }

    private int deleteAll(List<ProcessInstance> instances, String reason) {
        if (!instances.isEmpty()) {
            runtime.bulkDeleteProcessInstances(
                    instances.stream().map(ProcessInstance::getId).toList(), reason);
        }

        return instances.size();
    }
}
