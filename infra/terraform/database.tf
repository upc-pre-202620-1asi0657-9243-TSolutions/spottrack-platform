# MySQL 8.4 on its own VM, so the database no longer shares CPU, memory and failure
# domain with the API. The backend reaches it by a fixed internal IP; port 3306 is open
# only to the backend VM. Data lives on a separate disk, so it survives VM rebuilds.

resource "google_service_account" "database" {
  account_id   = "${local.name}-db"
  display_name = "SpotTrack ${var.env} database VM"
}

resource "google_project_iam_member" "database" {
  project = var.project_id
  role    = "roles/logging.logWriter"
  member  = google_service_account.database.member
}

# Only the two MySQL passwords, not the rest of the app secrets.
resource "google_secret_manager_secret_iam_member" "database" {
  for_each  = toset(["db-password", "mysql-root-password"])
  secret_id = google_secret_manager_secret.app[each.value].id
  role      = "roles/secretmanager.secretAccessor"
  member    = google_service_account.database.member
}

# Fixed internal IP, so DATABASE_URL never changes when the VM is rebuilt.
resource "google_compute_address" "database_internal" {
  name         = "${local.name}-db-internal"
  address_type = "INTERNAL"
  subnetwork   = "default"
  region       = var.region
}

resource "google_compute_disk" "database" {
  name = "${local.name}-db-data"
  type = "pd-balanced"
  zone = var.zone
  size = var.db_disk_size_gb
}

resource "google_compute_instance" "database" {
  name                      = "${local.name}-db"
  machine_type              = var.db_machine_type
  zone                      = var.zone
  tags                      = ["${local.name}-db"]
  allow_stopping_for_update = true

  boot_disk {
    initialize_params {
      # Debian GCE images ship with gcloud, used to read the MySQL secrets.
      image = "debian-cloud/debian-12"
      size  = 20
    }
  }

  attached_disk {
    source      = google_compute_disk.database.id
    device_name = "db-data"
  }

  network_interface {
    subnetwork = "default"
    network_ip = google_compute_address.database_internal.address
    # No public IP: outbound traffic (apt, Docker Hub, Secret Manager) goes through
    # Cloud NAT (network.tf).
  }

  service_account {
    email  = google_service_account.database.email
    scopes = ["cloud-platform"]
  }

  metadata = {
    enable-oslogin = "TRUE"
    name-prefix    = local.name
    startup-script = file("${path.module}/scripts/db-startup.sh")
  }

  depends_on = [
    google_secret_manager_secret_iam_member.database,
    google_secret_manager_secret_version.generated,
    google_compute_router_nat.main,
  ]
}

resource "google_compute_firewall" "database_mysql" {
  name        = "${local.name}-allow-mysql"
  network     = "default"
  source_tags = ["${local.name}-backend"]
  target_tags = ["${local.name}-db"]

  allow {
    protocol = "tcp"
    ports    = ["3306"]
  }
}
