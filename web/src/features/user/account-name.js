// How an account is named in the user management modals: its name, or its email when it has none.
export function accountName({ firstName, lastName, email }) {
  return [firstName, lastName].filter(Boolean).join(' ') || email;
}
