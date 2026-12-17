package repositories

import model.PillarAudit
import services.Dynamo

object PillarAuditRepository {

  def upsertPillarAudit(pillarAudit: PillarAudit): Unit = {
    pillarAudit.logAudit
    Dynamo.pillarAuditTable.putItem(pillarAudit.toItem)
  }
}
