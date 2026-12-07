function NotAvailableYet({ feature, explanation }) {
  return (
    <div className="not-available" role="status">
      <strong>{feature}: Not available yet</strong>
      <p>{explanation}</p>
    </div>
  )
}

export default NotAvailableYet
