resource "aws_cloudwatch_log_group" "application" {
  name              = "/${var.project_name}/application"
  retention_in_days = 7

  tags = {
    Name = "${var.project_name}-application"
  }
}

resource "aws_instance" "application" {
  ami                         = data.aws_ssm_parameter.amazon_linux_2023_ami.value
  instance_type               = var.ec2_instance_type
  subnet_id                   = aws_subnet.public.id
  vpc_security_group_ids      = [aws_security_group.application.id]
  iam_instance_profile        = aws_iam_instance_profile.ec2.name
  associate_public_ip_address = true
  user_data_replace_on_change = false

  user_data = <<-USERDATA
    #!/bin/bash
    set -euo pipefail
    dnf install -y docker jq
    systemctl enable --now docker
    systemctl enable --now amazon-ssm-agent
    printf '%s' '${base64encode(file("${path.module}/scripts/deploy-platform.sh"))}' | base64 --decode > /usr/local/bin/deploy-platform
    chmod 0755 /usr/local/bin/deploy-platform
  USERDATA

  root_block_device {
    volume_size           = 20
    volume_type           = "gp3"
    encrypted             = true
    delete_on_termination = true
  }

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
  }

  depends_on = [
    aws_cloudwatch_log_group.application,
    aws_iam_role_policy.ec2_runtime,
    aws_iam_role_policy_attachment.ec2_ssm
  ]

  tags = {
    Name = "${var.project_name}-application"
  }
}

resource "aws_cloudwatch_metric_alarm" "high_cpu" {
  alarm_name          = "${var.project_name}-high-cpu"
  alarm_description   = "Demo EC2 CPU averaged above 80% for two 5-minute periods."
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 2
  metric_name         = "CPUUtilization"
  namespace           = "AWS/EC2"
  period              = 300
  statistic           = "Average"
  threshold           = 80
  treat_missing_data  = "notBreaching"

  dimensions = {
    InstanceId = aws_instance.application.id
  }

  tags = {
    Name = "${var.project_name}-high-cpu"
  }
}
