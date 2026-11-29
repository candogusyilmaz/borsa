import { useLingui } from '@lingui/react/macro';
import { useDisclosure } from '@mantine/hooks';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import type { DashboardModel } from '../../hooks/use-dashboard-view';
import { DashboardHeaderDesktop } from './dashboard-header.desktop';
import { DashboardHeaderMobile } from './dashboard-header.mobile';
import { DeleteDashboardDialog } from './dashboard-options';

export function DashboardHeader({ model }: { model: DashboardModel }) {
  const { t } = useLingui();
  const isMobile = useIsMobile();
  const [deleteOpened, deleteDialog] = useDisclosure();
  const deletable = model.selected?.isDefault === false ? model.selected.id : undefined;

  return (
    <>
      {isMobile ? (
        <DashboardHeaderMobile model={model} canDelete={!!deletable} onRequestDelete={deleteDialog.open} />
      ) : (
        <DashboardHeaderDesktop model={model} canDelete={!!deletable} onRequestDelete={deleteDialog.open} />
      )}
      {deletable && (
        <DeleteDashboardDialog
          key={deletable}
          dashboardId={deletable}
          name={model.selected?.name || t`Dashboard`}
          opened={deleteOpened}
          onClose={deleteDialog.close}
        />
      )}
    </>
  );
}
