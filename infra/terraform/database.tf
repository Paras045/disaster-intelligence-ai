resource "aws_db_subnet_group" "database" {
  name       = "${var.project_name}-database"
  subnet_ids = [aws_subnet.database_a.id, aws_subnet.database_b.id]

  tags = {
    Name = "${var.project_name}-database"
  }
}

resource "aws_db_instance" "database" {
  identifier                  = "${var.project_name}-postgres"
  engine                      = "postgres"
  instance_class              = var.database_instance_class
  allocated_storage           = 20
  storage_type                = "gp3"
  storage_encrypted           = true
  db_name                     = var.database_name
  username                    = var.database_username
  manage_master_user_password = true
  db_subnet_group_name        = aws_db_subnet_group.database.name
  vpc_security_group_ids      = [aws_security_group.database.id]
  publicly_accessible         = false
  multi_az                    = false
  backup_retention_period     = 1
  auto_minor_version_upgrade  = true
  deletion_protection         = false
  skip_final_snapshot         = true
  apply_immediately           = true

  tags = {
    Name = "${var.project_name}-postgres"
  }
}

resource "aws_secretsmanager_secret" "app_config" {
  name                    = "/${var.project_name}/app-config"
  description             = "Runtime JWT and optional SES addresses; value is supplied out of band."
  recovery_window_in_days = 0

  tags = {
    Name = "${var.project_name}-app-config"
  }
}
