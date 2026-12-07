resource "aws_sqs_queue" "sos_reports_dlq" {
  name = "sos-reports-dlq"
}

resource "aws_sqs_queue" "sos_reports" {
  name                       = "sos-reports"
  visibility_timeout_seconds = 30
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.sos_reports_dlq.arn
    maxReceiveCount     = "3"
  })
}

resource "aws_sns_topic" "alerts" {
  name = "${var.project_name}-alerts"
}

resource "aws_ses_email_identity" "sender" {
  count = var.ses_from_email == "" ? 0 : 1
  email = var.ses_from_email
}
