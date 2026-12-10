import { useLingui } from '@lingui/react/macro';
import { useDisclosure } from '@mantine/hooks';
import { useState } from 'react';
import { useLockedIsMobile } from '~/shared/hooks/use-is-mobile';
import type { DashboardModel } from '../../hooks/use-dashboard-view';
import { DashboardHeaderDesktop } from './dashboard-header.desktop';
import { DashboardHeaderMobile } from './dashboard-header.mobile';
import { DeleteDashboardDialog } from './dashboard-options';

export function DashboardHeader({ model }: { model: DashboardModel }) {
  const { t } = useLingui();
  const [pickerOpened, picker] = useDisclosure();
  const [deleteTarget, setDeleteTarget] = useState<{ id: string; name: string }>();
  const [deleteOpened, deleteDialog] = useDisclosure();
  const isMobile = useLockedIsMobile(pickerOpened || deleteOpened);
  const deletable = model.selected?.isDefault === false ? model.selected.id : undefined;

  function requestDelete() {
    if (!deletable) return;
    setDeleteTarget({ id: deletable, name: model.selected?.name || t`Dashboard` });
    deleteDialog.open();
  }

  return (
    <>
      {isMobile ? (
        <DashboardHeaderMobile
          model={model}
          pickerOpened={pickerOpened}
          picker={picker}
          canDelete={!!deletable}
          onRequestDelete={requestDelete}
        />
      ) : (
        <DashboardHeaderDesktop
          model={model}
          pickerOpened={pickerOpened}
          picker={picker}
          canDelete={!!deletable}
          onRequestDelete={requestDelete}
        />
      )}
      {deleteTarget && (
        <DeleteDashboardDialog
          key={deleteTarget.id}
          dashboardId={deleteTarget.id}
          name={deleteTarget.name}
          opened={deleteOpened}
          onClose={deleteDialog.close}
          onDeleted={() => model.setSelectedId(undefined)}
        />
      )}
    </>
  );
}
