# Seams for a real airline are named now and built when a slice needs them

Status: accepted (2026-12-19)

`docs/architecture.md` names every swap point for a real airline: `BookingSystem`, `UpdateSource`, `MessageSender`,
`ModelClient`, and the airline feed and other-airline seat data. Each interface is created in code only when the
slice that needs it arrives. This keeps empty abstractions out of the build; the cost is that a seam written only in
docs can drift from the code until its slice lands.
