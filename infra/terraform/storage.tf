locals {
  resource_prefix = "${var.project_name}-${data.aws_caller_identity.current.account_id}-${replace(var.aws_region, "-", "")}"
}

resource "aws_s3_bucket" "frontend" {
  bucket        = "${local.resource_prefix}-web"
  force_destroy = false

  tags = {
    Name = "${var.project_name}-frontend"
  }
}

resource "aws_s3_bucket" "photos" {
  bucket        = "${local.resource_prefix}-photos"
  force_destroy = false

  tags = {
    Name = "${var.project_name}-photos"
  }
}

resource "aws_s3_bucket_public_access_block" "frontend" {
  bucket                  = aws_s3_bucket.frontend.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_public_access_block" "photos" {
  bucket                  = aws_s3_bucket.photos.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "frontend" {
  bucket = aws_s3_bucket.frontend.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "photos" {
  bucket = aws_s3_bucket.photos.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "photos" {
  bucket = aws_s3_bucket.photos.id

  rule {
    id     = "expire-demo-photos"
    status = "Enabled"
    filter {}

    expiration {
      days = 30
    }
  }
}

resource "aws_ecr_repository" "core_service" {
  name                 = "${var.project_name}/core-service"
  image_tag_mutability = "IMMUTABLE"
  force_delete         = true

  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_repository" "analytics_service" {
  name                 = "${var.project_name}/analytics-service"
  image_tag_mutability = "IMMUTABLE"
  force_delete         = true

  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_lifecycle_policy" "core_service" {
  repository = aws_ecr_repository.core_service.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Keep the latest five demo builds."
      selection = {
        tagStatus     = "tagged"
        tagPrefixList = ["sha-"]
        countType     = "imageCountMoreThan"
        countNumber   = 5
      }
      action = {
        type = "expire"
      }
    }]
  })
}

resource "aws_ecr_lifecycle_policy" "analytics_service" {
  repository = aws_ecr_repository.analytics_service.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Keep the latest five demo builds."
      selection = {
        tagStatus     = "tagged"
        tagPrefixList = ["sha-"]
        countType     = "imageCountMoreThan"
        countNumber   = 5
      }
      action = {
        type = "expire"
      }
    }]
  })
}
