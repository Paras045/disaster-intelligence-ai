# AWS demo deployment

This directory contains a low-cost, single-AZ demonstration deployment. It is
an academic coordination and analysis prototype, **not** a production
emergency-response service and not a replacement for emergency number 112.
The deployment has not been provisioned from this repository yet.

## Architecture

```mermaid
flowchart LR
    Browser -->|HTTPS| CDN[CloudFront]
    CDN -->|private origin| Web[S3 frontend bucket]
    CDN -->|/api and /health| Host[EC2 t3.small]
    Host --> Core[Spring Boot core-service]
    Host --> Analytics[FastAPI analytics-service]
    Core -->|private subnet| DB[(RDS PostgreSQL with PostGIS)]
    Core --> Queue[SQS SOS queue]
    Queue --> DLQ[SQS dead-letter queue]
    Core --> Topic[SNS alerts]
    Core -. optional email .-> SES[SES]
    Host --> Logs[CloudWatch log group and CPU alarm]
    Core -. future uploads .-> Photos[Private S3 photo bucket]
    GitHub[GitHub Actions OIDC] -->|push images| ECR[ECR repositories]
    GitHub -->|SSM deploy and static sync| Host
    GitHub -->|static sync| Web
```

The browser uses the CloudFront HTTPS origin as its single API base URL.
CloudFront serves the static React app from a private S3 origin and forwards
`/api/*` and `/health` to the EC2 application origin. The application host has
no SSH ingress; CI deploys through Systems Manager. The database is in private
subnets and accepts PostgreSQL connections only from the EC2 security group.
EC2 receives AWS access through an instance profile. GitHub Actions uses OIDC,
not stored AWS access keys.

The private photo bucket is provisioned for future pre-signed uploads, but the
current core service does not expose a photo-upload endpoint. The web UI keeps
this feature marked unavailable and does not upload files.

## Live URL

**Not deployed yet.** After provisioning and the first successful deployment,
the URL is emitted by Terraform:

```powershell
terraform -chdir=infra/terraform output -raw live_url
```

The GitHub deployment workflow also prints the live URL in its successful run.
This project does not have a pre-existing public deployment URL.

## One-time AWS setup

Requirements: Terraform 1.10.5+, AWS CLI v2, Docker, an AWS account with
permissions to create the listed resources, and a GitHub repository admin who
can add repository variables. Use a disposable demo AWS account if possible.

1. Authenticate the AWS CLI locally through an AWS SSO profile or another
   approved credential provider. Do not put access keys in the repository.
2. Create a unique, private, versioned and encrypted Terraform state bucket.
   The bucket is intentionally not managed by the demo stack so it survives
   `terraform destroy`:

   ```powershell
   cd infra/terraform
   .\bootstrap-state.ps1 -BucketName "your-globally-unique-state-bucket" -Region "us-east-1"
   Copy-Item backend.hcl.example backend.hcl
   Copy-Item terraform.tfvars.example terraform.tfvars
   ```

   Edit the two local files with the state bucket name, region, account
   repository, and optional SES sender address. These files are ignored by
   Git.
3. Initialize and provision the demo resources:

   ```powershell
   terraform init -backend-config=backend.hcl
   terraform fmt -check
   terraform validate
   terraform plan -var-file=terraform.tfvars
   terraform apply -var-file=terraform.tfvars
   ```

   Terraform creates a private RDS PostgreSQL instance; the core service's
   Flyway migration enables PostGIS when it starts. It also creates a small
   EC2 host, private frontend and photo buckets, CloudFront, SQS plus a DLQ,
   an SNS topic, an optional SES sender identity, ECR repositories, a
   CloudWatch log group and CPU alarm, and a GitHub OIDC deployment role.
4. Put the JWT secret and optional notification configuration in the
   provisioned Secrets Manager secret. Generate a random secret of at least
   32 characters; do not use the example placeholder:

   ```powershell
   Copy-Item app-config.secret.json.example app-config.secret.json
   # Edit app-config.secret.json locally with a generated JWT_SECRET.
   aws secretsmanager put-secret-value `
     --secret-id "/dipdemo/app-config" `
     --secret-string "file://app-config.secret.json" `
     --region "us-east-1"
   ```

   If `NOTIFICATIONS_SNS_SES_ENABLED` is `"true"`, set both email addresses.
   Also set Terraform's `ses_from_email` to the same sender address, verify
   that identity in SES, and request SES production access if sending to
   unverified recipients. Otherwise keep it `"false"`; alerts use the logging
   notification implementation.
5. Add these **repository variables** in GitHub settings (not GitHub secrets):

   - `AWS_REGION`: the Terraform region.
   - `TF_STATE_BUCKET`: the state bucket created in step 2.
   - `AWS_DEPLOY_ROLE_ARN`: value from
     `terraform output -raw github_actions_role_arn`.

   The IAM trust policy permits only this repository's `main` branch.
   No long-lived AWS credentials are needed in GitHub.
6. Merge the workflow to `main`. Every push and pull request runs analytics
   pytest, Java JUnit/Testcontainers tests, frontend lint, and a production
   build. A push to `main` after those checks pass builds and pushes immutable
   Docker images, publishes the frontend, deploys the containers through SSM,
   invalidates CloudFront, and checks `/health`.

Terraform output values and the state file contain infrastructure metadata.
Treat the state bucket as sensitive, keep its public-access block and
encryption enabled, and never commit state, `.tfvars`, `backend.hcl`, or
`app-config.secret.json`.

## Configuration and limitations

- The defaults are `db.t4g.micro`, a single-AZ 20 GiB encrypted RDS database,
  and one `t3.small` EC2 instance with a 20 GiB encrypted disk. Instance
  sizing is for low-traffic demonstration only; both services share 2 GiB of
  host memory and can run out of memory under heavier analytics workloads.
- There is no load balancer, autoscaling, multi-AZ database, custom domain,
  WAF, automated database restore, or production disaster-recovery setup.
- CloudFront uses its default HTTPS certificate and the `PriceClass_100`
  edge network. CloudFront-to-EC2 origin traffic uses HTTP inside AWS; the API
  is only reachable through the CloudFront-managed origin IP ranges.
- RDS's generated database password is stored by AWS Secrets Manager. The
  JWT secret and optional SES configuration are also read from Secrets
  Manager at deployment time. The SQS queue uses the EC2 instance role.
- The frontend and photo buckets are private. The photo bucket expires
  objects after 30 days, but there is currently no upload API.
- SES identities may need verification and SES may be in sandbox mode.
- The analytics data sources include historical records and provider values
  identified as reanalysis/simulated. Discharge model output is experimental,
  has known baseline weaknesses, and is a high-flow indicator—not a flood
  prediction or verified warning.

See the [discharge model card](../analytics-service/models/MODEL_CARD.md) for
the data, evaluation, and model limitations.

## Cleanup after the demo

To stop ongoing AWS charges, first remove stored objects from the two
Terraform-managed buckets, then destroy the demo stack:

Run these commands from `infra/terraform/`:

```powershell
$frontendBucket = terraform output -raw frontend_bucket_name
$photoBucket = terraform output -raw photo_bucket_name
aws s3 rm "s3://$frontendBucket" --recursive
aws s3 rm "s3://$photoBucket" --recursive
terraform destroy -var-file=terraform.tfvars
```

`terraform destroy` removes the EC2 host and disk, RDS database, CloudFront
distribution, S3 frontend/photo buckets, ECR repositories and images, SQS
queues, SNS topic, SES identity, CloudWatch log group/alarm, security groups,
and VPC. CloudFront deletion can take several minutes. RDS is configured
without a final snapshot to keep cleanup simple; export anything you need
before destroying it. The separate Terraform state bucket is retained and can
also incur a small storage charge; delete it separately only after the stack
is destroyed and you no longer need its state history.
