package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest

object AttendanceNotificationHelper {
  private const val CHANNEL_ID = "attendance_approvals"
  private const val CHANNEL_NAME = "Resoluciones de asistencia"
  private const val CHANNEL_DESCRIPTION =
    "Notificaciones cuando un supervisor o administrativo aprueba o rechaza una solicitud de asistencia."

  private const val REMINDER_CHANNEL_ID = "attendance_reminders"
  private const val REMINDER_CHANNEL_NAME = "Recordatorios de jornada"
  private const val REMINDER_CHANNEL_DESCRIPTION =
    "Alertas antes y después del horario programado para marcar ingreso y salida de parque."

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  fun ensureChannel(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (manager.getNotificationChannel(CHANNEL_ID) == null) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        CHANNEL_NAME,
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = CHANNEL_DESCRIPTION
      }
      manager.createNotificationChannel(channel)
    }
    if (manager.getNotificationChannel(REMINDER_CHANNEL_ID) == null) {
      val reminderChannel = NotificationChannel(
        REMINDER_CHANNEL_ID,
        REMINDER_CHANNEL_NAME,
        NotificationManager.IMPORTANCE_HIGH,
      ).apply {
        description = REMINDER_CHANNEL_DESCRIPTION
      }
      manager.createNotificationChannel(reminderChannel)
    }
  }

  fun notifyShiftReminder(
    context: Context,
    notificationId: Int,
    title: String,
    body: String,
  ) {
    if (!hasNotificationPermission(context)) return
    ensureChannel(context)
    val launchIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      notificationId,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher_round)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setContentIntent(pendingIntent)
      .setAutoCancel(true)
      .build()
    try {
      NotificationManagerCompat.from(context).notify(notificationId, notification)
    } catch (_: SecurityException) {
      // Ignore if permission revoked at runtime
    }
  }

  fun cancelShiftReminder(context: Context, notificationId: Int) {
    try {
      NotificationManagerCompat.from(context).cancel(notificationId)
    } catch (_: Exception) {
      // Ignore
    }
  }

  fun notifyApprovalResolutions(
    context: Context,
    requests: List<AttendanceApprovalRequest>,
  ) {
    if (requests.isEmpty() || !hasNotificationPermission(context)) return
    ensureChannel(context)

    val launchIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      1001,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val nm = NotificationManagerCompat.from(context)
    val toPost = requests.take(3)
    toPost.forEach { req ->
      val approved = req.resolvedStatus == ApprovalStatus.APPROVED
      val title = if (approved) {
        "Solicitud aprobada · ${req.displayDate}"
      } else {
        "Solicitud rechazada · ${req.displayDate}"
      }
      val roleText = req.resolvedByRoleLabel
      val resolverText = buildString {
        if (req.resolvedByName.isNotBlank()) {
          append("Por ${req.resolvedByName}")
          if (roleText.isNotBlank()) append(" ($roleText)")
        }
      }
      val noteText = if (!approved && req.resolutionNote.isNotBlank()) {
        " · Motivo: ${req.resolutionNote}"
      } else if (req.resolutionNote.isNotBlank()) {
        " · ${req.resolutionNote}"
      } else {
        ""
      }
      val body = "${req.resolvedType.label} · ${req.projectName}" +
        (if (resolverText.isNotBlank()) " · $resolverText" else "") +
        noteText

      val builder = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher_round)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)

      try {
        nm.notify(req.id.hashCode(), builder.build())
      } catch (_: SecurityException) {
        // Permission revoked between check and notify
      }
    }

    if (requests.size > 3) {
      val extra = requests.size - 3
      val summary = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher_round)
        .setContentTitle("Resoluciones de asistencia")
        .setContentText("Tienes $extra resoluciones adicionales pendientes de revisar.")
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)
        .build()
      try {
        nm.notify(9099, summary)
      } catch (_: SecurityException) {
        // Ignore
      }
    }
  }

  fun notifyAdvanceRejections(
    context: Context,
    advances: List<com.example.model.ExpenseAdvanceRequest>,
  ) {
    if (advances.isEmpty() || !hasNotificationPermission(context)) return
    ensureChannel(context)

    val launchIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      2021,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val nm = NotificationManagerCompat.from(context)
    advances.take(3).forEach { adv ->
      val byRole = adv.rejectedByRole.ifBlank { "Revisión" }
      val byName = adv.rejectedByName.ifBlank { "" }
      val title = "Anticipo rechazado · $byRole"
      val reasonTxt = adv.rejectionComment.ifBlank { "Revisa el motivo en la bandeja de anticipos." }
      val body = buildString {
        append(adv.requesterName.ifBlank { adv.requesterEmail })
        if (adv.projectName.isNotBlank()) append(" · ${adv.projectName}")
        append(" · ${com.example.model.formatClpCurrency(adv.amount)}")
        if (byName.isNotBlank()) append(" · Por $byName")
        append(" · Motivo: $reasonTxt")
      }
      val builder = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher_round)
        .setContentTitle(title)
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)

      try {
        nm.notify(("adv_rej_${adv.id}").hashCode(), builder.build())
      } catch (_: SecurityException) {
        // Ignore
      }
    }
  }
}
