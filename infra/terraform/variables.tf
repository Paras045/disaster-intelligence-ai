variable "aws_region" {
  description = "AWS region for the demo stack."
  type        = string
  default     = "us-east-1"
}

variable "project_name" {
  description = "Short lowercase prefix used for AWS resource names."
  type        = string
  default     = "dipdemo"

  validation {
    condition     = can(regex("^[a-z0-9-]{3,20}$", var.project_name))
    error_message = "project_name must be 3-20 lowercase letters, digits, or hyphens."
  }
}

variable "github_repository" {
  description = "GitHub owner/repository allowed to assume the deploy role."
  type        = string
  default     = "Paras045/disaster-intelligence-ai"

  validation {
    condition     = can(regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$", var.github_repository))
    error_message = "github_repository must use owner/repository format."
  }
}

variable "terraform_state_bucket" {
  description = "Existing private S3 bucket used by the Terraform S3 backend."
  type        = string

  validation {
    condition     = length(var.terraform_state_bucket) >= 3
    error_message = "terraform_state_bucket must be the name of the bootstrapped state bucket."
  }
}

variable "database_name" {
  description = "Initial PostgreSQL database name."
  type        = string
  default     = "disaster_intelligence"
}

variable "database_username" {
  description = "RDS master username; RDS generates and stores its password."
  type        = string
  default     = "disaster"
}

variable "database_instance_class" {
  description = "Small, single-AZ PostgreSQL instance class for the demo."
  type        = string
  default     = "db.t4g.micro"
}

variable "ec2_instance_type" {
  description = "Small x86 EC2 host for both application containers."
  type        = string
  default     = "t3.small"
}

variable "ses_from_email" {
  description = "Optional sender address to register as an SES identity."
  type        = string
  default     = ""
}
