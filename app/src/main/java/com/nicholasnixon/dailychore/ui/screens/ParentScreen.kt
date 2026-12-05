package com.nicholasnixon.dailychore.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nicholasnixon.dailychore.R
import com.nicholasnixon.dailychore.data.model.Chore
import com.nicholasnixon.dailychore.data.model.Reward
import com.nicholasnixon.dailychore.ui.theme.DailyChoreTheme
import com.nicholasnixon.dailychore.viewmodel.ChoreUiState
import com.nicholasnixon.dailychore.viewmodel.ChoreViewModel.Companion.PIN_LENGTH

/**
 * Where the parent sets things up: add/edit/delete chores and rewards.
 * Everything is in one LazyColumn so the whole screen scrolls together.
 */
@Composable
fun ParentScreen(
    state: ChoreUiState,
    onAddChore: (String, Int) -> Unit,
    onEditChore: (chore: Chore, title: String, points: Int) -> Unit,
    onDeleteChore: (Chore) -> Unit,
    onAddReward: (String, Int) -> Unit,
    onEditReward: (reward: Reward, title: String, cost: Int) -> Unit,
    onDeleteReward: (Reward) -> Unit,
    onChangePin: (current: String, new: String) -> Boolean,
    modifier: Modifier = Modifier,
    // Defaults let tests and previews leave these out.
    signedInEmail: String? = null,
    onSignOut: () -> Unit = {}
) {
    var showChangePin by rememberSaveable { mutableStateOf(false) }
    var showSignOut by rememberSaveable { mutableStateOf(false) }
    // The id of the chore/reward being edited (null = no edit dialog open).
    // We keep the id, not the object, so rememberSaveable can store it on rotation, and the
    // dialog closes by itself if the item is deleted meanwhile (e.g. on another phone).
    var editingChoreId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingRewardId by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(stringResource(R.string.tab_parent), style = MaterialTheme.typography.headlineMedium)
                Text(
                    stringResource(R.string.parent_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // --- Chores section (one card: form + list) ---
        item {
            SectionCard(title = stringResource(R.string.section_chores)) {
                AddItemForm(
                    nameLabel = stringResource(R.string.chore_name),
                    numberLabel = stringResource(R.string.points_label),
                    buttonLabel = stringResource(R.string.add_chore),
                    onAdd = onAddChore
                )
                if (state.chores.isEmpty()) {
                    Text(
                        stringResource(R.string.parent_no_chores),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.chores.forEach { chore ->
                    ItemRow(
                        title = chore.title,
                        detail = stringResource(R.string.chore_points, chore.points),
                        onEdit = { editingChoreId = chore.id },
                        onDelete = { onDeleteChore(chore) }
                    )
                }
            }
        }

        // --- Rewards section ---
        item {
            SectionCard(title = stringResource(R.string.section_rewards)) {
                AddItemForm(
                    nameLabel = stringResource(R.string.reward_name),
                    numberLabel = stringResource(R.string.cost_label),
                    buttonLabel = stringResource(R.string.add_reward),
                    onAdd = onAddReward
                )
                if (state.rewards.isEmpty()) {
                    Text(
                        stringResource(R.string.parent_no_rewards),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.rewards.forEach { reward ->
                    ItemRow(
                        title = reward.title,
                        detail = pluralStringResource(R.plurals.reward_cost, reward.cost, reward.cost),
                        onEdit = { editingRewardId = reward.id },
                        onDelete = { onDeleteReward(reward) }
                    )
                }
            }
        }

        item {
            OutlinedButton(onClick = { showChangePin = true }) {
                Text("🔑  " + stringResource(R.string.change_pin))
            }
        }

        // --- Account (only reachable behind the PIN, so a child can't sign out) ---
        item {
            SectionCard(title = stringResource(R.string.section_account)) {
                Text(
                    stringResource(R.string.signed_in_as, signedInEmail.orEmpty()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = { showSignOut = true }) {
                    Text(stringResource(R.string.sign_out))
                }
            }
        }
    }

    if (showChangePin) {
        ChangePinDialog(
            onChangePin = onChangePin,
            onDismiss = { showChangePin = false }
        )
    }

    state.chores.find { it.id == editingChoreId }?.let { chore ->
        EditItemDialog(
            title = stringResource(R.string.edit_chore),
            nameLabel = stringResource(R.string.chore_name),
            numberLabel = stringResource(R.string.points_label),
            initialName = chore.title,
            initialNumber = chore.points,
            onSave = { name, points -> onEditChore(chore, name, points) },
            onDismiss = { editingChoreId = null }
        )
    }

    state.rewards.find { it.id == editingRewardId }?.let { reward ->
        EditItemDialog(
            title = stringResource(R.string.edit_reward),
            nameLabel = stringResource(R.string.reward_name),
            numberLabel = stringResource(R.string.cost_label),
            initialName = reward.title,
            initialNumber = reward.cost,
            onSave = { name, cost -> onEditReward(reward, name, cost) },
            onDismiss = { editingRewardId = null }
        )
    }

    if (showSignOut) {
        AlertDialog(
            onDismissRequest = { showSignOut = false },
            title = { Text(stringResource(R.string.sign_out_title)) },
            text = { Text(stringResource(R.string.sign_out_message)) },
            confirmButton = {
                TextButton(onClick = { showSignOut = false; onSignOut() }) {
                    Text(stringResource(R.string.sign_out))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOut = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

/**
 * Asks for the current PIN and a new one. Stays open with an error if the current PIN is wrong.
 * NumberPassword shows the number keyboard; PasswordVisualTransformation shows dots instead of digits.
 */
@Composable
private fun ChangePinDialog(onChangePin: (String, String) -> Boolean, onDismiss: () -> Unit) {
    var current by rememberSaveable { mutableStateOf("") }
    var new by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }

    // Only digits, at most PIN_LENGTH of them.
    fun clean(typed: String) = typed.filter { it.isDigit() }.take(PIN_LENGTH)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_pin)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = clean(it); wrong = false },
                    label = { Text(stringResource(R.string.change_pin_current)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = wrong
                )
                OutlinedTextField(
                    value = new,
                    onValueChange = { new = clean(it) },
                    label = { Text(stringResource(R.string.change_pin_new)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                if (wrong) {
                    Text(
                        stringResource(R.string.change_pin_wrong),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (onChangePin(current, new)) onDismiss() else wrong = true },
                enabled = current.length == PIN_LENGTH && new.length == PIN_LENGTH
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/**
 * Changes the name and number (points or cost) of an existing chore or reward.
 * Starts filled in with the current values; Save is greyed out until both are valid
 * (the same rules as the add form).
 */
@Composable
private fun EditItemDialog(
    title: String,
    nameLabel: String,
    numberLabel: String,
    initialName: String,
    initialNumber: Int,
    onSave: (name: String, number: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var number by rememberSaveable { mutableStateOf(initialNumber.toString()) }
    val numberValue = number.toIntOrNull()
    val canSave = name.isNotBlank() && numberValue != null && numberValue > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(nameLabel) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { typed -> number = typed.filter { it.isDigit() }.take(4) },
                    label = { Text(numberLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim(), numberValue ?: 0); onDismiss() },
                enabled = canSave
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** A rounded card holding one section (a title, the add form, and the list). */
@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

/** One existing chore or reward, with edit (pencil) and delete (bin) buttons. */
@Composable
private fun ItemRow(title: String, detail: String, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(detail, style = MaterialTheme.typography.bodyMedium)
        IconButton(onClick = onEdit) {
            Icon(
                painterResource(R.drawable.ic_edit),
                // Read out by screen readers, e.g. "Edit Make bed".
                contentDescription = stringResource(R.string.edit_item, title)
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                painterResource(R.drawable.ic_delete),
                // Read out by screen readers, e.g. "Delete Make bed".
                contentDescription = stringResource(R.string.delete_item, title)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ParentScreenPreview() {
    DailyChoreTheme {
        ParentScreen(
            state = ChoreUiState(
                chores = listOf(Chore("1", "Make bed", 5)),
                rewards = listOf(Reward("1", "Sticker", 5))
            ),
            onAddChore = { _, _ -> },
            onEditChore = { _, _, _ -> },
            onDeleteChore = {},
            onAddReward = { _, _ -> },
            onEditReward = { _, _, _ -> },
            onDeleteReward = {},
            onChangePin = { _, _ -> true },
            signedInEmail = "parent@example.com",
            onSignOut = {}
        )
    }
}
