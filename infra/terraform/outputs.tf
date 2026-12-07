output "live_url" {
  description = "CloudFront HTTPS URL for the frontend and same-origin API."
  value       = "https://${aws_cloudfront_distribution.site.domain_name}"
}

output "cloudfront_distribution_id" {
  value = aws_cloudfront_distribution.site.id
}

output "application_instance_id" {
  value = aws_instance.application.id
}

output "aws_account_id" {
  value = data.aws_caller_identity.current.account_id
}

output "aws_region" {
  value = var.aws_region
}

output "core_ecr_repository_url" {
  value = aws_ecr_repository.core_service.repository_url
}

output "analytics_ecr_repository_url" {
  value = aws_ecr_repository.analytics_service.repository_url
}

output "frontend_bucket_name" {
  value = aws_s3_bucket.frontend.bucket
}

output "photo_bucket_name" {
  value = aws_s3_bucket.photos.bucket
}

output "database_endpoint" {
  value = aws_db_instance.database.address
}

output "database_name" {
  value = var.database_name
}

output "database_secret_arn" {
  value = aws_db_instance.database.master_user_secret[0].secret_arn
}

output "app_config_secret_arn" {
  value = aws_secretsmanager_secret.app_config.arn
}

output "sos_queue_url" {
  value = aws_sqs_queue.sos_reports.url
}

output "alerts_topic_arn" {
  value = aws_sns_topic.alerts.arn
}

output "cloudwatch_log_group_name" {
  value = aws_cloudwatch_log_group.application.name
}

output "github_actions_role_arn" {
  value = aws_iam_role.github_actions.arn
}
