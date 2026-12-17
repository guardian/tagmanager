package repositories

import model.AppAudit
import services.Dynamo

object AppAuditRepository {
  def upsertAppAudit(appAudit: AppAudit): Unit = {
    appAudit.logAudit
    Dynamo.appAuditTable.putItem(appAudit.toItem)
  }
}
