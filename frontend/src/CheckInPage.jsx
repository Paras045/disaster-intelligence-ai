import NotAvailableYet from './NotAvailableYet'

function CheckInPage() {
  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Mark myself safe</h2>
          <p>Self check-in is intended to help coordinate response efforts.</p>
        </div>
      </div>
      <NotAvailableYet
        feature="Check-in registration and lookup"
        explanation="The database has a check-ins table, but core-service does not expose check-in endpoints yet. No location or safety status has been submitted."
      />
    </div>
  )
}

export default CheckInPage
