package design.inherent.reform.migration;

import design.inherent.reform.operation.OperationDescriptor;
import design.inherent.reform.operation.OperationHandle;
import java.util.UUID;

/** Original-owner source evolution; observations and selections never grant write authority. */
public interface MigrationActions<T> {
  MigrationStatus status();

  OperationHandle<MigrationInspection> inspect(OperationDescriptor.EntryPoint entry);

  OperationHandle<MigrationPreview<T>> preview(OperationDescriptor.EntryPoint entry);

  OperationHandle<MigrationReceipt<T>> commit(
      OperationDescriptor.EntryPoint entry, MigrationPlan<T> plan);

  OperationHandle<MigrationReconciliation<T>> reconcile(
      OperationDescriptor.EntryPoint entry, UUID operationId);

  OperationHandle<MigrationReceipt<T>> resume(
      OperationDescriptor.EntryPoint entry, MigrationResumePlan<T> plan);

  OperationHandle<MigrationReceipt<T>> restore(
      OperationDescriptor.EntryPoint entry,
      RecoveryPointRef point,
      MigrationInspection expectedCurrent);
}
